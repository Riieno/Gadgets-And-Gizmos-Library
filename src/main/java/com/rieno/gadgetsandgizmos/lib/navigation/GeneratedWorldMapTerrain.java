package com.rieno.gadgetsandgizmos.lib.navigation;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.chunk.storage.ChunkStorage;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.regex.Pattern;

// Read generated terrain without loading chunks. Callers own viewer and dimension authorization.
public final class GeneratedWorldMapTerrain{
    private static final int LAST_DETAIL_STEP = 4;
    private static final int TILE_LIFETIME = 400;
    private static final int REGION_SIZE = 512;
    private static final int REGION_SIDE = 32;
    private static final int PIXELS = WorldMapTile.SIZE * WorldMapTile.SIZE;
    private static final long NO_CHUNK = Long.MIN_VALUE;
    private static final int OVERVIEW_READS_PER_BATCH = 64;
    private static final long OVERVIEW_WORK_NANOS = TimeUnit.MILLISECONDS.toNanos(65);
    private static final Pattern REGION_NAME = Pattern.compile("r\\.(-?\\d+)\\.(-?\\d+)\\.mca");
    private static final Map<MinecraftServer, Cache> CACHES = new WeakHashMap<>();
    private static final ThreadPoolExecutor WORKER = new ThreadPoolExecutor(1, 1, 20, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(8), work -> {
                Thread thread = new Thread(work, "Generated world map");
                thread.setDaemon(true);
                return thread;
            });

    private GeneratedWorldMapTerrain(){}

    // Call on the server thread. Replies return there, with no pixels when work has to be deferred.
    public static void request(ServerPlayer viewer, ServerLevel level, WorldMapTile tile, int request,
                               Consumer<CompoundTag> reply){
        var response = tile.toTag();
        response.putInt("Request", request);
        var server = viewer.server;
        if(level.getServer() != server || !tile.dimension().equals(level.dimension().location())) return;
        var cache = CACHES.computeIfAbsent(server, ignored -> new Cache());
        int tick = server.getTickCount();
        if(tick - cache.asked.getOrDefault(viewer.getUUID(), tick - 3) < 3 || cache.waiting.containsKey(viewer.getUUID())){
            reply.accept(response);
            return;
        }
        cache.asked.put(viewer.getUUID(), tick);
        if(cache.asked.size() > server.getPlayerCount() + 16){
            cache.asked.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
        }
        var sample = cache.tiles.get(tile);
        if(sample != null && !sample.tile.more() && tick - sample.tick < TILE_LIFETIME){
            writeTile(response, sample.tile);
            reply.accept(response);
            return;
        }

        var work = cache.pending.get(tile);
        if(work == null){
            if(cache.sampledTick == tick || cache.pending.size() >= 8){ reply.accept(response); return; }
            cache.sampledTick = tick;
            var path = DimensionType.getStorageFolder(level.dimension(), server.getWorldPath(LevelResource.ROOT)).resolve("region");
            var loaded = tile.step() <= LAST_DETAIL_STEP ? LoadedWorldMapTerrain.sample(level, tile) : null;
            var storage = level.getChunkSource().chunkMap;
            int minY = level.getMinBuildHeight(), height = level.getHeight();
            try{
                work = CompletableFuture.supplyAsync(() -> loaded == null
                        ? cache.overviews.sample(cache.index, path, storage, tile, minY, height)
                        : new TilePixels(detail(cache.index, path, storage, tile, minY, height, loaded), false), WORKER);
            }catch(RejectedExecutionException busy){ reply.accept(response); return; }
            cache.pending.put(tile, work);
            work.whenComplete((pixels, err) -> server.execute(() -> {
                cache.pending.remove(tile);
                if(pixels != null){
                    cache.tiles.put(tile, new Sample(server.getTickCount(), pixels));
                    if(cache.tiles.size() > 192) cache.tiles.remove(cache.tiles.keySet().iterator().next());
                }
            }));
        }
        cache.waiting.put(viewer.getUUID(), request);
        work.whenComplete((pixels, err) -> server.execute(() -> {
            cache.waiting.remove(viewer.getUUID(), request);
            if(server.getPlayerList().getPlayer(viewer.getUUID()) != viewer) return;
            if(pixels != null) writeTile(response, pixels);
            reply.accept(response);
        }));
    }

    private static void writeTile(CompoundTag response, TilePixels tile){
        response.putIntArray("Pixels", tile.pixels.clone());
        if(tile.more) response.putBoolean("More", true);
    }

    private static int[] detail(RegionIndex index, Path directory, ChunkStorage storage, WorldMapTile tile,
                                int minY, int height, int[] pixels){
        Map<Long, SavedSurface> surfaces = new HashMap<>();
        for(int z = 0; z < WorldMapTile.SIZE; z++) for(int x = 0; x < WorldMapTile.SIZE; x++){
            int pixel = z * WorldMapTile.SIZE + x;
            if(pixels[pixel] != 0) continue;
            int worldX = tile.minX() + x * tile.step(), worldZ = tile.minZ() + z * tile.step();
            int chunkX = worldX >> 4, chunkZ = worldZ >> 4;
            long key = ChunkPos.asLong(chunkX, chunkZ);
            if(!surfaces.containsKey(key)){
                int[] offsets = index.offsets(regionPath(directory, chunkX >> 5, chunkZ >> 5));
                int slot = (chunkZ & 31) * REGION_SIDE + (chunkX & 31);
                boolean saved = slot < offsets.length && offsets[slot] != 0;
                surfaces.put(key, saved ? readSurface(storage, key, height) : null);
            }
            var saved = surfaces.get(key);
            if(saved != null) pixels[pixel] = saved.color(worldX, worldZ, minY);
        }
        return pixels;
    }

    private static SavedSurface readSurface(ChunkStorage storage, long key, int height){
        try{
            var chunk = storage.read(new ChunkPos(key)).get(2, TimeUnit.SECONDS).orElse(null);
            if(chunk == null) return null;
            String status = chunk.getString("Status");
            if(!"minecraft:full".equals(status) && !"full".equals(status)) return null;
            long[] heights = chunk.getCompound("Heightmaps").getLongArray("WORLD_SURFACE");
            return heights.length == 0 ? null
                    : new SavedSurface(new SimpleBitStorage(Mth.ceillog2(height + 1), 256, heights), chunk);
        }catch(InterruptedException interrupted){
            Thread.currentThread().interrupt();
            return null;
        }catch(java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException | RuntimeException unreadable){
            return null;
        }
    }

    private static final class SavedSurface{
        private static final Codec<PalettedContainerRO<BlockState>> STATES = PalettedContainer.codecRO(Block.BLOCK_STATE_REGISTRY,
                BlockState.CODEC, PalettedContainer.Strategy.SECTION_STATES, Blocks.AIR.defaultBlockState());
        final SimpleBitStorage heights;
        final Map<Integer, CompoundTag> sections = new HashMap<>();
        final Map<Integer, PalettedContainerRO<BlockState>> palette = new HashMap<>();

        SavedSurface(SimpleBitStorage heights, CompoundTag chunk){
            this.heights = heights;
            for(var raw : chunk.getList("sections", Tag.TAG_COMPOUND)){
                var section = (CompoundTag)raw;
                if(section.contains("block_states", Tag.TAG_COMPOUND)) sections.put((int)section.getByte("Y"), section.getCompound("block_states"));
            }
        }

        int color(int x, int z, int minY){
            int localX = x & 15, localZ = z & 15;
            int surface = heights.get(localZ * 16 + localX);
            if(surface == 0) return 0;
            int y = minY + surface - 1, sectionY = y >> 4;
            if(!palette.containsKey(sectionY)){
                var tag = sections.get(sectionY);
                palette.put(sectionY, tag == null ? null : STATES.parse(NbtOps.INSTANCE, tag).result().orElse(null));
            }
            var states = palette.get(sectionY);
            if(states == null) return 0;
            MapColor color;
            try{ color = states.get(localX, y & 15, localZ).getMapColor(EmptyBlockGetter.INSTANCE, new BlockPos(x, y, z)); }
            catch(RuntimeException needsWorld){ return 0; }
            return color.calculateRGBColor(MapColor.Brightness.NORMAL);
        }

        int[] colors(int chunkX, int chunkZ, int minY){
            int[] result = new int[17];
            int count = 0, red = 0, green = 0, blue = 0;
            for(int z = 0; z < 4; z++) for(int x = 0; x < 4; x++){
                int color = color(chunkX + x * 4 + 2, chunkZ + z * 4 + 2, minY);
                result[z * 4 + x] = color;
                if(color == 0) continue;
                count++;
                red += color & 255;
                green += color >>> 8 & 255;
                blue += color >>> 16 & 255;
            }
            if(count > 0) result[16] = 0xFF000000 | blue / count << 16 | green / count << 8 | red / count;
            return result;
        }
    }

    // Find a saved chunk for each occupied pixel, including terrain between regular sampling points.
    private static OverviewTile overview(RegionIndex index, Path directory, WorldMapTile tile){
        var overview = new OverviewTile();
        int minX = Math.floorDiv(tile.minX(), REGION_SIZE), maxX = Math.floorDiv(tile.minX() + tile.span() - 1, REGION_SIZE);
        int minZ = Math.floorDiv(tile.minZ(), REGION_SIZE), maxZ = Math.floorDiv(tile.minZ() + tile.span() - 1, REGION_SIZE);
        if((long)(maxX - minX + 1) * (maxZ - minZ + 1) <= 64){
            for(int x = minX; x <= maxX; x++) for(int z = minZ; z <= maxZ; z++) paintRegion(index, directory, x, z, tile, overview);
        }else{
            for(long region : index.regions(directory)){
                int x = ChunkPos.getX(region), z = ChunkPos.getZ(region);
                if(x >= minX && x <= maxX && z >= minZ && z <= maxZ) paintRegion(index, directory, x, z, tile, overview);
            }
        }
        return overview;
    }

    private static void paintRegion(RegionIndex index, Path directory, int x, int z, WorldMapTile tile, OverviewTile overview){
        if(tile.step() >= REGION_SIZE){
            int column = (x * REGION_SIZE - tile.minX()) / tile.step();
            int row = (z * REGION_SIZE - tile.minZ()) / tile.step();
            int pixel = row * WorldMapTile.SIZE + column;
            if(overview.full(pixel)) return;
            int[] offsets = index.offsets(regionPath(directory, x, z));
            for(int slot = 0; slot < offsets.length; slot++){
                if(offsets[slot] != 0){ overview.cover(pixel, x * REGION_SIDE + slot % REGION_SIDE,
                        z * REGION_SIDE + slot / REGION_SIDE); }
                if(overview.full(pixel)) break;
            }
            return;
        }
        int[] offsets = index.offsets(regionPath(directory, x, z));
        for(int indexInRegion = 0; indexInRegion < offsets.length; indexInRegion++){
            if(offsets[indexInRegion] == 0) continue;
            int blockX = x * REGION_SIZE + (indexInRegion % REGION_SIDE) * 16;
            int blockZ = z * REGION_SIZE + (indexInRegion / REGION_SIDE) * 16;
            int left = Math.floorDiv(blockX - tile.minX(), tile.step());
            int top = Math.floorDiv(blockZ - tile.minZ(), tile.step());
            int right = Math.floorDiv(blockX + 15 - tile.minX(), tile.step());
            int bottom = Math.floorDiv(blockZ + 15 - tile.minZ(), tile.step());
            for(int zz = Math.max(top, 0); zz <= Math.min(bottom, WorldMapTile.SIZE - 1); zz++){
                for(int xx = Math.max(left, 0); xx <= Math.min(right, WorldMapTile.SIZE - 1); xx++){
                    overview.cover(zz * WorldMapTile.SIZE + xx, blockX >> 4, blockZ >> 4);
                }
            }
        }
    }

    private static Path regionPath(Path directory, int x, int z){ return directory.resolve("r." + x + "." + z + ".mca"); }

    // Answer wide requests in small batches, sharing decoded colors across overlapping views and zoom levels.
    private static final class OverviewSampler{
        private final Map<WorldMapTile, OverviewTile> tiles = new LinkedHashMap<>(32, .75F, true);
        private final Map<ChunkColorKey, ChunkColors> colors = new LinkedHashMap<>(256, .75F, true);

        TilePixels sample(RegionIndex index, Path directory, ChunkStorage storage, WorldMapTile tile, int minY, int height){
            long now = System.nanoTime();
            var area = tiles.get(tile);
            if(area == null || area.cursor == PIXELS && now - area.created >= RegionIndex.LIFETIME){
                area = overview(index, directory, tile);
                tiles.put(tile, area);
                if(tiles.size() > 96) tiles.remove(tiles.keySet().iterator().next());
            }
            long stop = System.nanoTime() + OVERVIEW_WORK_NANOS;
            int remaining = OVERVIEW_READS_PER_BATCH;
            while(area.cursor < PIXELS){
                // Visit different parts of the tile in each batch, even when it fills the whole viewport.
                int pixel = area.cursor * 337 & (PIXELS - 1);
                long chunk = area.chunks[area.tryIndex][pixel];
                if(chunk != NO_CHUNK){
                    var key = new ChunkColorKey(tile.dimension(), chunk);
                    var stored = colors.get(key);
                    if(stored == null || now - stored.sampled >= RegionIndex.LIFETIME){
                        if(remaining == 0 || System.nanoTime() >= stop) break;
                        remaining--;
                        int chunkX = ChunkPos.getX(chunk) << 4, chunkZ = ChunkPos.getZ(chunk) << 4;
                        var surface = readSurface(storage, chunk, height);
                        stored = new ChunkColors(now, surface == null ? null : surface.colors(chunkX, chunkZ, minY));
                        colors.put(key, stored);
                        if(colors.size() > 8192) colors.remove(colors.keySet().iterator().next());
                    }
                    if(stored.pixels != null){
                        int localX = (tile.minX() + (pixel % WorldMapTile.SIZE) * tile.step()) & 15;
                        int localZ = (tile.minZ() + (pixel / WorldMapTile.SIZE) * tile.step()) & 15;
                        area.pixels[pixel] = tile.step() < 16 ? stored.pixels[(localZ >> 2) * 4 + (localX >> 2)] : stored.pixels[16];
                    }
                    if(area.pixels[pixel] == 0 && ++area.tryIndex < area.chunks.length) continue;
                }
                area.tryIndex = 0;
                area.cursor++;
            }
            return new TilePixels(area.pixels.clone(), area.cursor < PIXELS);
        }
    }

    private static final class OverviewTile{
        final long[][] chunks = new long[4][PIXELS];
        final int[] pixels = new int[PIXELS];
        final long created = System.nanoTime();
        int cursor, tryIndex;

        OverviewTile(){ for(var row : chunks) java.util.Arrays.fill(row, NO_CHUNK); }

        boolean full(int pixel){ return chunks[chunks.length - 1][pixel] != NO_CHUNK; }

        void cover(int pixel, int x, int z){
            long chunk = ChunkPos.asLong(x, z);
            for(var row : chunks){
                if(row[pixel] == chunk) return;
                if(row[pixel] == NO_CHUNK){ row[pixel] = chunk; return; }
            }
        }
    }

    // Confined to the map worker. Refresh headers and region listings as the world saves new chunks.
    private static final class RegionIndex{
        private static final long LIFETIME = TimeUnit.SECONDS.toNanos(30);
        private static final int[] EMPTY = new int[0];
        private final Map<Path, RegionFiles> directories = new HashMap<>();
        private final Map<Path, RegionHeader> headers = new LinkedHashMap<>(32, .75F, true);

        long[] regions(Path directory){
            long now = System.nanoTime();
            var known = directories.get(directory);
            if(known != null && now - known.time < LIFETIME) return known.positions;
            long[] positions;
            try(var files = Files.list(directory)){
                positions = files.map(path -> REGION_NAME.matcher(path.getFileName().toString())).filter(matcher -> matcher.matches())
                        .mapToLong(matcher -> ChunkPos.asLong(Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)))).toArray();
            }catch(IOException | NumberFormatException unreadable){ positions = new long[0]; }
            directories.put(directory, new RegionFiles(now, positions));
            return positions;
        }

        int[] offsets(Path file){
            long now = System.nanoTime();
            var known = headers.get(file);
            if(known != null && now - known.time < LIFETIME) return known.offsets;
            int[] offsets = EMPTY;
            try(var channel = FileChannel.open(file, StandardOpenOption.READ)){
                ByteBuffer header = ByteBuffer.allocate(REGION_SIDE * REGION_SIDE * Integer.BYTES);
                while(header.hasRemaining() && channel.read(header) > 0){ }
                if(!header.hasRemaining()){
                    header.flip();
                    offsets = new int[REGION_SIDE * REGION_SIDE];
                    header.asIntBuffer().get(offsets);
                }
            }catch(IOException unreadable){ }
            headers.put(file, new RegionHeader(now, offsets));
            if(headers.size() > 1024) headers.remove(headers.keySet().iterator().next());
            return offsets;
        }
    }

    private static final class Cache{
        final Map<WorldMapTile, Sample> tiles = new LinkedHashMap<>(32, .75F, true);
        final Map<WorldMapTile, CompletableFuture<TilePixels>> pending = new HashMap<>();
        final Map<UUID, Integer> asked = new HashMap<>(), waiting = new HashMap<>();
        final RegionIndex index = new RegionIndex();
        final OverviewSampler overviews = new OverviewSampler();
        int sampledTick = Integer.MIN_VALUE;
    }

    private record RegionFiles(long time, long[] positions){}
    private record RegionHeader(long time, int[] offsets){}
    private record Sample(int tick, TilePixels tile){}
    private record TilePixels(int[] pixels, boolean more){}
    private record ChunkColorKey(net.minecraft.resources.ResourceLocation dimension, long pos){}
    private record ChunkColors(long sampled, @org.jetbrains.annotations.Nullable int[] pixels){}
}
