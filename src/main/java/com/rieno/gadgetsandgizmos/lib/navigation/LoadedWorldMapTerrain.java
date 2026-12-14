package com.rieno.gadgetsandgizmos.lib.navigation;

import com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces;
import com.rieno.gadgetsandgizmos.lib.probe.LoadedTerrainAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

// Sample terrain around an authorized map anchor without adding any chunk tickets.
public final class LoadedWorldMapTerrain{
    private static final int MAX_TILES = 160;
    private static final int SAMPLE_LIFETIME = 200;
    private static final Map<MinecraftServer, Cache> CACHES = new WeakHashMap<>();

    private LoadedWorldMapTerrain(){}

    public static int radius(MinecraftServer server){
        return (server.getPlayerList().getViewDistance() + 1) * 16;
    }

    // The consumer must validate that the viewer may use the anchor before requesting a tile.
    // Missing colors identify unloaded or out-of-range terrain. A deferred response has no pixels.
    public static CompoundTag tile(ServerPlayer viewer, ServerPlayer anchor, WorldMapTile tile, int request){
        CompoundTag result = tile.toTag();
        result.putInt("Request", request);
        ServerLevel level = anchor.serverLevel();
        var position = WorldSpaces.toWorldPosition(anchor, anchor.position());
        int radius = radius(viewer.server);
        if(level.getServer() != viewer.server || !tile.dimension().equals(level.dimension().location())
                || !tile.intersects(position.x, position.z, radius)) return result;

        Cache cache = CACHES.computeIfAbsent(viewer.server, ignored -> new Cache());
        int tick = viewer.server.getTickCount();
        if(tick - cache.requests.getOrDefault(viewer.getUUID(), tick - 4) < 3) return result;
        cache.requests.put(viewer.getUUID(), tick);
        if(cache.requests.size() > viewer.server.getPlayerCount() + 16){
            cache.requests.keySet().removeIf(id -> viewer.server.getPlayerList().getPlayer(id) == null);
        }
        Sample sample = cache.tiles.get(tile);
        if(sample == null || tick - sample.tick >= SAMPLE_LIFETIME){
            if(cache.sampledTick == tick) return result;
            cache.sampledTick = tick;
            sample = new Sample(tick, sample(level, tile));
            cache.tiles.put(tile, sample);
            if(cache.tiles.size() > MAX_TILES) cache.tiles.remove(cache.tiles.keySet().iterator().next());
        }

        int[] pixels = sample.pixels.clone();
        for(int z = 0; z < WorldMapTile.SIZE; z++) for(int x = 0; x < WorldMapTile.SIZE; x++){
            if(Math.abs(tile.minX() + x * tile.step() - position.x) > radius
                    || Math.abs(tile.minZ() + z * tile.step() - position.z) > radius){
                pixels[z * WorldMapTile.SIZE + x] = 0;
            }
        }
        result.putIntArray("Pixels", pixels);
        return result;
    }

    static int[] sample(ServerLevel level, WorldMapTile tile){
        var terrain = new LoadedTerrainAccess();
        terrain.beginTick(level);
        var pos = new BlockPos.MutableBlockPos();
        int[] pixels = new int[WorldMapTile.SIZE * WorldMapTile.SIZE];
        for(int x = 0; x < WorldMapTile.SIZE; x++){
            int previousHeight = Integer.MIN_VALUE;
            int worldX = tile.minX() + x * tile.step();
            for(int z = 0; z < WorldMapTile.SIZE; z++){
                int worldZ = tile.minZ() + z * tile.step();
                var chunk = terrain.chunkAt(worldX, worldZ);
                if(chunk == null){ previousHeight = Integer.MIN_VALUE; continue; }
                int height = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, worldX & 15, worldZ & 15);
                pos.set(worldX, height, worldZ);
                var color = chunk.getBlockState(pos).getMapColor(level, pos);
                if(color != MapColor.NONE){
                    var shade = previousHeight == Integer.MIN_VALUE || height == previousHeight ? MapColor.Brightness.NORMAL
                            : height > previousHeight ? MapColor.Brightness.HIGH : MapColor.Brightness.LOW;
                    pixels[z * WorldMapTile.SIZE + x] = color.calculateRGBColor(shade);
                }
                previousHeight = height;
            }
        }
        return pixels;
    }

    private static final class Cache{
        final Map<WorldMapTile, Sample> tiles = new LinkedHashMap<>(64, .75F, true);
        final Map<UUID, Integer> requests = new LinkedHashMap<>();
        int sampledTick = Integer.MIN_VALUE;
    }

    private record Sample(int tick, int[] pixels){}
}
