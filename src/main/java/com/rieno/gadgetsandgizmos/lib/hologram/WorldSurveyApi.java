package com.rieno.gadgetsandgizmos.lib.hologram;

import com.rieno.gadgetsandgizmos.lib.physics.SableAssemblyHullApi;
import com.rieno.gadgetsandgizmos.lib.physics.SableLevelApi;
import com.rieno.gadgetsandgizmos.lib.physics.SableTransformApi;
import com.rieno.gadgetsandgizmos.lib.navigation.TickWorkBudget;
import com.rieno.gadgetsandgizmos.lib.util.LongKeySnapshot;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.BitSet;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;
import java.lang.ref.WeakReference;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import com.rieno.gadgetsandgizmos.lib.physics.BlockSectionChanges;

// Capture live game objects on the owning server thread; workers only receive value objects
public final class WorldSurveyApi{
    private static final Map<ServerLevel, Cache> LEVELS = new WeakHashMap<>();
    private WorldSurveyApi(){}

    public static WorldSurvey capture(ServerLevel level, Vec3 center, int chunkWidth){
        return capture(level, center, chunkWidth, true, false);
    }

    // Navigation needs terrain and moving bodies; it does not consume peripheral living-entity data
    public static WorldSurvey captureNavigation(ServerLevel level, Vec3 center, int chunkWidth){
        return capture(level, center, chunkWidth, false, false);
    }

    // Heights and moving bodies only; block ids, properties and living entities are omitted
    public static WorldSurvey captureTerrain(ServerLevel level, Vec3 center, int chunkWidth){
        return capture(level, center, chunkWidth, false, true);
    }

    // Read terrain under requested footprints on the server thread without constructing a region snapshot.
    // The reader is valid only during this call. Unloaded or unsampled columns return NaN.
    public static <T> T withTerrainHeights(ServerLevel level, Function<ToDoubleFunction<AABB>, T> read){
        requireServerThread(level);
        Cache cache = LEVELS.computeIfAbsent(level, ignored -> new Cache());
        long tick = level.getGameTime();
        try(var work = cache.terrainWork.claim(tick)){
            var query = new HeightQuery(level, cache, tick, work);
            try{ return read.apply(query); }
            finally{ query.closed = true; cache.trim(); }
        }
    }

    private static void requireServerThread(ServerLevel level){
        if(!level.getServer().isSameThread()) throw new IllegalStateException("World surveys require the server thread");
    }

    private static WorldSurvey capture(ServerLevel level, Vec3 center, int chunkWidth, boolean includeLiving, boolean heightsOnly){
        requireServerThread(level);
        HologramRegion region = new HologramRegion(new ChunkPos(BlockPos.containing(center)), chunkWidth);
        Cache cache = LEVELS.computeIfAbsent(level, ignored -> new Cache());
        long tick = level.getGameTime();
        if(cache.tick != tick){ cache.tick = tick; cache.remaining = 8192; cache.frames.clear(); cache.bodies = null; }
        long bodyRevision = com.rieno.gadgetsandgizmos.lib.physics.SableAssemblyTopologyInvalidation.revision(level);
        if(cache.bodyRevision != bodyRevision){
            cache.bodyRevision = bodyRevision; cache.bodies = null; cache.frames.clear();
        }
        FrameKey key = new FrameKey(region, includeLiving, heightsOnly);
        WorldSurvey existing = cache.frames.get(key);
        if(existing != null) return existing;
        Terrain terrain = cache.regions.computeIfAbsent(new TerrainKey(region, heightsOnly), value -> new Terrain(value.region()));
        Map<Long, WorldSurvey.ColumnChunk> changed = null;
        try(var work = cache.work.claim(tick)){
            for(ChunkPos pos : terrain.positions){
                long id = pos.toLong();
                Entry entry = cache.entry(level, id, tick, work, cache.remaining > 0);
                LevelChunk chunk = entry == null ? null : entry.source.get();
                WorldSurvey.ColumnChunk next = chunk == null ? null : entry.publish(level, chunk, tick, heightsOnly, work);
                if(terrain.chunks.get(id) != next){
                    if(changed == null) changed = new Long2ObjectOpenHashMap<>(terrain.chunks);
                    if(next == null) changed.remove(id); else changed.put(id, next);
                }
            }
        }
        if(changed != null) terrain.chunks = LongKeySnapshot.copyOf(changed);
        cache.trim();
        while(cache.regions.size() > 16) cache.regions.remove(cache.regions.keySet().iterator().next());
        var bounds = region.bounds(level.getMinBuildHeight(), level.getMaxBuildHeight());
        if(cache.bodies == null){
            Map<UUID, WorldSurvey.Body> bodies = new LinkedHashMap<>();
            for(var body : SableLevelApi.subLevels(level)){
                if(body.isRemoved()) continue;
                var box = SableAssemblyHullApi.worldBounds(body);
                if(box == null) continue;
                var rotation = body.logicalPose().orientation();
                Vec3 velocity = com.rieno.gadgetsandgizmos.lib.physics.SableBodyMotion.velocity(body);
                bodies.put(body.getUniqueId(), new WorldSurvey.Body(body.getUniqueId(), body.getName() == null ? "" : body.getName(),
                        box.getCenter(), velocity, List.of(rotation.x(), rotation.y(), rotation.z(), rotation.w()), box));
            }
            cache.bodies = Map.copyOf(bodies);
        }
        Map<UUID, WorldSurvey.Body> bodies = new LinkedHashMap<>();
        cache.bodies.forEach((id, body) -> {
            var box = body.bounds();
            if(box.maxX >= bounds.minX && box.minX <= bounds.maxX && box.maxZ >= bounds.minZ && box.minZ <= bounds.maxZ) bodies.put(id, body);
        });
        Map<UUID, WorldSurvey.Living> entities = new LinkedHashMap<>();
        if(includeLiving) for(var entity : level.getEntities((net.minecraft.world.entity.Entity)null, bounds, val -> val instanceof LivingEntity && val.isAlive())){
            LivingEntity living = (LivingEntity)entity;
            Vec3 position = SableTransformApi.projectOut(level, living.position());
            if(!bounds.contains(position)) continue;
            entities.put(living.getUUID(), new WorldSurvey.Living(living.getUUID(), living.getName().getString(),
                    BuiltInRegistries.ENTITY_TYPE.getKey(living.getType()).toString(), position, living.getDeltaMovement().scale(20), living.getHealth()));
        }
        WorldSurvey result = new WorldSurvey(tick, region, terrain.chunks, bodies, entities);
        cache.frames.put(key, result);
        return result;
    }

    public static void invalidate(ServerLevel level, ChunkPos pos){
        Cache cache = LEVELS.get(level);
        if(cache == null) return;
        Entry entry = cache.chunks.remove(pos.toLong());
        if(entry != null) entry.close();
        cache.missing.remove(pos.toLong());
        cache.invalidateFrames(pos);
    }

    public static void forget(ServerLevel level){
        Cache cache = LEVELS.remove(level);
        if(cache != null) cache.chunks.values().forEach(Entry::close);
    }

    public static void clear(){
        LEVELS.values().forEach(cache -> cache.chunks.values().forEach(Entry::close));
        LEVELS.clear();
    }

    private static boolean contains(HologramRegion region, ChunkPos pos){
        return pos.x >= region.minX() && pos.x <= region.maxX() && pos.z >= region.minZ() && pos.z <= region.maxZ();
    }

    private record FrameKey(HologramRegion region, boolean living, boolean heightsOnly){}
    private record TerrainKey(HologramRegion region, boolean heightsOnly){}

    private static final class HeightQuery implements ToDoubleFunction<AABB>{
        private final ServerLevel level;
        private final Cache cache;
        private final long tick;
        private final TickWorkBudget.Slice work;
        private final int minHeight;
        private long lastChunk;
        private Entry lastEntry;
        private boolean closed;

        private HeightQuery(ServerLevel level, Cache cache, long tick, TickWorkBudget.Slice work){
            this.level = level; this.cache = cache; this.tick = tick; this.work = work;
            minHeight = level.getMinBuildHeight();
        }

        @Override public double applyAsDouble(AABB bounds){
            if(closed) throw new IllegalStateException("Terrain height reader has closed");
            int minX = net.minecraft.util.Mth.floor(bounds.minX), maxX = net.minecraft.util.Mth.floor(bounds.maxX);
            int minZ = net.minecraft.util.Mth.floor(bounds.minZ), maxZ = net.minecraft.util.Mth.floor(bounds.maxZ);
            if((long)maxX - minX >= 496 || (long)maxZ - minZ >= 496) return Double.NaN;
            double height = Double.NEGATIVE_INFINITY;
            for(int x = minX >> 4; x <= maxX >> 4; x++) for(int z = minZ >> 4; z <= maxZ >> 4; z++){
                long id = ChunkPos.asLong(x, z);
                Entry entry = lastEntry != null && lastChunk == id ? lastEntry : cache.entry(level, id, tick, work, true);
                LevelChunk chunk = entry == null ? null : entry.source.get();
                if(chunk == null) return Double.NaN;
                lastChunk = id;
                lastEntry = entry;
                if(entry.tiles == null){
                    if(!work.available()) return Double.NaN;
                    entry.tiles = new TerrainColumnHeights();
                }
                int baseX = x << 4, baseZ = z << 4;
                double bound = entry.tiles.height(Math.max(0, minX - baseX), Math.max(0, minZ - baseZ),
                        Math.min(15, maxX - baseX), Math.min(15, maxZ - baseZ), work::available,
                        (localX, localZ) -> SurfaceHologramSampler.surfaceHeight(chunk, localX, localZ, minHeight));
                if(!Double.isFinite(bound)) return Double.NaN;
                height = Math.max(height, bound);
            }
            return height;
        }
    }

    private static final class Terrain{
        private final List<ChunkPos> positions = new ArrayList<>();
        private Map<Long, WorldSurvey.ColumnChunk> chunks = Map.of();
        private Terrain(HologramRegion region){
            for(int x = region.minX(); x <= region.maxX(); x++) for(int z = region.minZ(); z <= region.maxZ(); z++) positions.add(new ChunkPos(x, z));
            positions.sort(Comparator.comparingInt(pos -> Math.abs(pos.x - region.center().x) + Math.abs(pos.z - region.center().z)));
        }
    }

    private static final class Entry implements BlockSectionChanges.Listener{
        private final WeakReference<LevelChunk> source;
        private final Cache owner;
        private final ChunkPos pos;
        private final Columns full = new Columns();
        private final Columns heights = new Columns();
        private TerrainColumnHeights tiles;
        private final List<AutoCloseable> subscriptions = new ArrayList<>();

        private Entry(LevelChunk chunk, Cache owner){
            source = new WeakReference<>(chunk); this.owner = owner; pos = chunk.getPos();
            for(var section : chunk.getSections()) subscriptions.add(BlockSectionChanges.listen(section, this));
        }

        @Override public void changed(int x, int z){
            boolean hadFrame = full.dirty.isEmpty() || heights.dirty.isEmpty();
            full.changed(x, z);
            heights.changed(x, z);
            if(tiles != null) tiles.invalidate(x, z);
            if(hadFrame) owner.invalidateFrames(pos);
        }

        private WorldSurvey.ColumnChunk publish(ServerLevel level, LevelChunk chunk, long tick, boolean heightsOnly, TickWorkBudget.Slice work){
            Columns data = heightsOnly ? heights : full;
            if(!data.dirty.isEmpty()){
                if(!work.available() || owner.remaining <= 0) return null;
                if(data.pending == null) data.pending = data.published == null
                        ? new ArrayList<>(java.util.Collections.nCopies(256, null)) : new ArrayList<>(data.published.columns());
                for(int index = data.dirty.nextSetBit(0); index >= 0; index = data.dirty.nextSetBit(index + 1)){
                    if(owner.remaining <= 0 || !work.available()) return null;
                    owner.remaining--;
                    int x = index / 16, z = index % 16;
                    int y = SurfaceHologramSampler.surfaceHeight(chunk, x, z, level.getMinBuildHeight());
                    WorldSurvey.Surface surface;
                    if(heightsOnly) surface = new WorldSurvey.Surface(y, "", Map.of());
                    else{
                        BlockState state = chunk.getBlockState(new BlockPos(pos.getMinBlockX() + x, y, pos.getMinBlockZ() + z));
                        Map<String, String> properties = new LinkedHashMap<>();
                        state.getValues().forEach((property, value) -> properties.put(property.getName(), value.toString()));
                        surface = new WorldSurvey.Surface(y, BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(), properties);
                    }
                    data.pending.set(index, surface);
                    data.dirty.clear(index);
                }
                data.published = new WorldSurvey.ColumnChunk(pos.x, pos.z, tick, data.pending);
                data.pending = null;
            }
            if(data.published != null && tick - data.published.tick() >= 20){
                // Renew existing freshness metadata without sampling unchanged terrain
                data.published = new WorldSurvey.ColumnChunk(pos.x, pos.z, tick, data.published.columns());
            }
            return data.published;
        }

        private void close(){
            for(var subscription : subscriptions) try{ subscription.close(); }catch(Exception ignored){}
            subscriptions.clear();
        }
    }

    private static final class Columns{
        private final BitSet dirty = new BitSet(256);
        private List<WorldSurvey.Surface> pending;
        private WorldSurvey.ColumnChunk published;
        private Columns(){ dirty.set(0, 256); }
        private void changed(int x, int z){
            if(x < 0 || z < 0) dirty.set(0, 256); else dirty.set((x & 15) * 16 + (z & 15));
        }
    }

    private static final class Cache{
        private long tick = Long.MIN_VALUE;
        private int remaining;
        private Map<UUID, WorldSurvey.Body> bodies;
        private long bodyRevision = Long.MIN_VALUE;
        private final TickWorkBudget work = new TickWorkBudget(2_000_000L, 2_000_000L);
        private final TickWorkBudget terrainWork = new TickWorkBudget(1_000_000L, 350_000L);
        private final Long2ObjectLinkedOpenHashMap<Entry> chunks = new Long2ObjectLinkedOpenHashMap<>(256);
        private final Long2LongOpenHashMap missing = new Long2LongOpenHashMap();
        private final Map<TerrainKey, Terrain> regions = new LinkedHashMap<>(16, .75F, true);
        private final Map<FrameKey, WorldSurvey> frames = new LinkedHashMap<>();
        private void invalidateFrames(ChunkPos pos){ frames.keySet().removeIf(key -> contains(key.region(), pos)); }

        private Entry entry(ServerLevel level, long key, long tick, TickWorkBudget.Slice work, boolean allowLoad){
            Entry entry = chunks.getAndMoveToLast(key);
            if(entry != null && entry.source.get() != null) return entry;
            if(!allowLoad || missing.containsKey(key) && tick - missing.get(key) < 20 || !work.available()) return null;
            LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key));
            if(entry != null){ entry.close(); chunks.remove(key); }
            if(chunk == null){ missing.put(key, tick); return null; }
            missing.remove(key);
            entry = new Entry(chunk, this);
            chunks.put(key, entry);
            return entry;
        }

        private void trim(){
            while(chunks.size() > 4096) chunks.removeFirst().close();
            if(missing.size() > 4096) missing.clear();
        }
    }
}
