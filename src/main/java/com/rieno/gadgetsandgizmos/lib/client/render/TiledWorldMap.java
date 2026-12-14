package com.rieno.gadgetsandgizmos.lib.client.render;

import com.rieno.gadgetsandgizmos.lib.navigation.NavigationMapProjection;
import com.rieno.gadgetsandgizmos.lib.navigation.WorldMapTile;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

// Own terrain textures, pan and cursor-anchored zoom independently of the map host.
public final class TiledWorldMap implements AutoCloseable{
    private static final AtomicInteger IDS = new AtomicInteger();
    private static final AtomicInteger REQUEST_IDS = new AtomicInteger();
    private static final int CACHE_SIZE = 96;
    private static final int MAX_UPLOADS_PER_FRAME = 8;
    private final String namespace;
    private final Map<WorldMapTile, Texture> terrain = new LinkedHashMap<>(32, .75F, true);
    private final WorldMapCoverage coverage = new WorldMapCoverage();
    private final Map<WorldMapTile, Refresh> refresh = new LinkedHashMap<>(64, .75F, true);
    private final Map<WorldMapTile, Long> retry = new LinkedHashMap<>();
    private ResourceLocation dimension;
    private Vec3 center = Vec3.ZERO;
    private double span = 448;
    private int left, top, width = 1, height = 1;
    private long lastRequest = -1_000;
    private Request pending;
    private ViewTiles view;

    public TiledWorldMap(String namespace){ this.namespace = namespace; }

    public void layout(int left, int top, int width, int height){
        this.left = left;
        this.top = top;
        this.width = Math.max(1, width);
        this.height = Math.max(1, height);
    }

    public @Nullable ResourceLocation dimension(){ return dimension; }

    public void center(ResourceLocation dimension, Vec3 position){
        this.dimension = dimension;
        moveCenter(position);
    }

    public boolean contains(double x, double y){
        return x >= left && y >= top && x < left + width && y < top + height;
    }

    public NavigationMapProjection.Point project(Vec3 world){
        var point = frame().project(world);
        return new NavigationMapProjection.Point(left + point.x(), top + point.y());
    }

    public void pan(double dx, double dy){
        double scale = frame().scale();
        moveCenter(center.add(-dx / scale, 0, -dy / scale));
    }

    public void zoom(double x, double y, double steps){
        var fixed = frame().unproject(x - left, y - top);
        span = Math.clamp(span * Math.pow(1.35, -steps), 16, 2D * WorldMapTile.WORLD_LIMIT);
        moveCenter(center.add(fixed.subtract(frame().unproject(x - left, y - top))));
    }

    public int scaleBarBlocks(int pixels){
        return Math.max(1, Integer.highestOneBit((int)(pixels / frame().scale())));
    }

    private void moveCenter(Vec3 pos){
        center = new Vec3(Math.clamp(pos.x, -WorldMapTile.WORLD_LIMIT, WorldMapTile.WORLD_LIMIT), 0,
                Math.clamp(pos.z, -WorldMapTile.WORLD_LIMIT, WorldMapTile.WORLD_LIMIT));
    }

    private NavigationMapProjection frame(){ return new NavigationMapProjection(center, 0, width, height, span); }

    public GuiPoseScissor clip(GuiGraphics graphics){
        return GuiPoseScissor.push(graphics, left, top, left + width, top + height);
    }

    // Paint retained coverage at the current scale, with nearby parent tiles filling in during zoom-in.
    public void render(GuiGraphics graphics){
        graphics.fill(left, top, left + width, top + height, 0xFF223032);
        if(dimension == null) return;
        var frame = frame();
        var layout = viewTiles(frame);
        int uploads = MAX_UPLOADS_PER_FRAME;
        if(!layout.parent.isEmpty()) uploads = drawTiles(graphics, frame, layout.parent, uploads);
        drawTiles(graphics, frame, layout.detail, uploads);
    }

    private int drawTiles(GuiGraphics graphics, NavigationMapProjection frame, List<WorldMapTile> tiles, int uploads){
        for(var tile : tiles){
            var pixels = coverage.get(tile);
            if(pixels == null) continue;
            var texture = terrain.get(tile);
            if(uploads > 0 && (texture == null || texture.source != pixels || texture.revision != pixels.revision)){
                texture = upload(tile, pixels, texture);
                uploads--;
            }
            if(texture == null) continue;
            var start = frame.project(new Vec3(tile.minX(), 0, tile.minZ()));
            var end = frame.project(new Vec3(tile.minX() + tile.span(), 0, tile.minZ() + tile.span()));
            if(end.x() < 0 || end.y() < 0 || start.x() >= width || start.y() >= height) continue;
            int x = left + (int)Math.round(start.x()), y = top + (int)Math.round(start.y());
            int w = left + (int)Math.round(end.x()) - x, h = top + (int)Math.round(end.y()) - y;
            if(w > 0 && h > 0) graphics.blit(texture.id, x, y, w, h, 0, 0,
                    WorldMapTile.SIZE, WorldMapTile.SIZE, WorldMapTile.SIZE, WorldMapTile.SIZE);
        }
        return uploads;
    }

    // The host authorizes and transports tile requests. Keep only one outstanding request per view.
    public @Nullable Request nextRequest(Predicate<WorldMapTile> canRequest){
        long now = Util.getMillis();
        if(dimension == null || now - lastRequest < 180 || pending != null && now - lastRequest < 4_000) return null;
        lastRequest = now;
        retry.values().removeIf(until -> now >= until);
        WorldMapTile next = null;
        boolean refining = false;
        for(var tile : visibleTiles()){
            var known = refresh.get(tile);
            if(known != null && now < known.due || retry.containsKey(tile) || !canRequest.test(tile)) continue;
            // Start every visible tile before continuing partial requests or refreshing completed terrain.
            if(known == null){ next = tile; break; }
            if(next == null || known.more && !refining){ next = tile; refining = known.more; }
        }
        pending = next == null ? null : new Request(next, REQUEST_IDS.incrementAndGet());
        if(pending != null) retry.put(next, now + 700);
        return pending;
    }

    private List<WorldMapTile> visibleTiles(){
        return viewTiles(frame()).detail;
    }

    private ViewTiles viewTiles(NavigationMapProjection frame){
        if(view != null && view.dimension.equals(dimension) && view.frame.equals(frame)) return view;
        int step = tileStep(frame);
        view = new ViewTiles(dimension, frame, visibleTiles(frame, step), step < WorldMapTile.MAX_STEP
                ? visibleTiles(frame, step * 2) : List.of());
        return view;
    }

    private static int tileStep(NavigationMapProjection frame){
        return Integer.highestOneBit(Math.clamp((int)Math.ceil(2 / frame.scale()), 1, WorldMapTile.MAX_STEP));
    }

    private List<WorldMapTile> visibleTiles(NavigationMapProjection frame, int step){
        int tileSpan = WorldMapTile.SIZE * step;
        var min = frame.unproject(0, 0);
        var max = frame.unproject(width, height);
        int minX = tileIndex(min.x, tileSpan), maxX = tileIndex(max.x, tileSpan);
        int minZ = tileIndex(min.z, tileSpan), maxZ = tileIndex(max.z, tileSpan);
        List<WorldMapTile> tiles = new ArrayList<>();
        for(int x = minX; x <= maxX; x++) for(int z = minZ; z <= maxZ; z++) tiles.add(new WorldMapTile(dimension, step, x, z));
        tiles.sort(Comparator.comparingDouble(tile -> {
            double dx = tile.minX() + tileSpan * .5 - center.x, dz = tile.minZ() + tileSpan * .5 - center.z;
            return dx * dx + dz * dz;
        }));
        return tiles;
    }

    private static int tileIndex(double world, int tileSpan){
        return (int)Math.floor(Math.clamp(world, -WorldMapTile.WORLD_LIMIT, WorldMapTile.WORLD_LIMIT) / tileSpan);
    }

    public void accept(CompoundTag response){
        if(pending == null || response.getInt("Request") != pending.id
                || !pending.tile.equals(WorldMapTile.fromTag(response))) return;
        var tile = pending.tile;
        pending = null;
        int[] pixels = response.getIntArray("Pixels");
        if(pixels.length != WorldMapTile.SIZE * WorldMapTile.SIZE) return;
        boolean complete = true, drawsTerrain = false;
        for(int pixel : pixels){
            complete &= pixel != 0;
            drawsTerrain |= pixel != 0;
        }
        if(drawsTerrain) coverage.retain(tile, pixels);
        boolean more = response.getBoolean("More");
        refresh.put(tile, new Refresh(Util.getMillis() + (more ? 350 : complete || !drawsTerrain ? 30_000 : 12_000), more));
        if(refresh.size() > CACHE_SIZE * 4) refresh.remove(refresh.keySet().iterator().next());
    }

    private Texture upload(WorldMapTile tile, WorldMapCoverage.Tile pixels, @Nullable Texture previous){
        var id = previous == null ? ResourceLocation.fromNamespaceAndPath(namespace, "dynamic/world_map/" + IDS.incrementAndGet())
                : previous.id;
        var texture = previous == null ? new DynamicTexture(WorldMapTile.SIZE, WorldMapTile.SIZE, true) : previous.image;
        var image = texture.getPixels();
        for(int z = 0; z < WorldMapTile.SIZE; z++) for(int x = 0; x < WorldMapTile.SIZE; x++){
            image.setPixelRGBA(x, z, pixels.pixels[z * WorldMapTile.SIZE + x]);
        }
        texture.upload();
        if(previous == null) Minecraft.getInstance().getTextureManager().register(id, texture);
        var updated = new Texture(id, texture, pixels, pixels.revision);
        terrain.put(tile, updated);
        if(terrain.size() > CACHE_SIZE) release(terrain.remove(terrain.keySet().iterator().next()));
        return updated;
    }

    private static void release(@Nullable Texture texture){
        if(texture != null) Minecraft.getInstance().getTextureManager().release(texture.id);
    }

    @Override public void close(){
        terrain.values().forEach(TiledWorldMap::release);
        terrain.clear();
        coverage.clear();
        refresh.clear();
        retry.clear();
        pending = null;
        view = null;
    }

    public record Request(WorldMapTile tile, int id){}
    private record Texture(ResourceLocation id, DynamicTexture image, WorldMapCoverage.Tile source, int revision){}
    private record Refresh(long due, boolean more){}
    private record ViewTiles(ResourceLocation dimension, NavigationMapProjection frame,
                             List<WorldMapTile> detail, List<WorldMapTile> parent){}
}
