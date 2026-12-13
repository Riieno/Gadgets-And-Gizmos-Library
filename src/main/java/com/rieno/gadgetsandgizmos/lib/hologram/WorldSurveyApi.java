package com.rieno.gadgetsandgizmos.lib.hologram;

import com.rieno.gadgetsandgizmos.lib.physics.SableAssemblyHullApi;
import com.rieno.gadgetsandgizmos.lib.physics.SableLevelApi;
import com.rieno.gadgetsandgizmos.lib.physics.SableTransformApi;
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
import java.lang.ref.WeakReference;
import net.minecraft.world.level.chunk.LevelChunk;
import com.rieno.gadgetsandgizmos.lib.physics.BlockSectionChanges;

// Capture live game objects on the owning server thread; workers only receive value objects
public final class WorldSurveyApi{
    private static final Map<ServerLevel, Cache> LEVELS = new WeakHashMap<>();
    private WorldSurveyApi(){}

    public static WorldSurvey capture(ServerLevel level, Vec3 center, int chunkWidth){
        return capture(level, center, chunkWidth, true);
    }

    // Navigation needs terrain and moving bodies; it does not consume peripheral living-entity data
    public static WorldSurvey captureNavigation(ServerLevel level, Vec3 center, int chunkWidth){
        return capture(level, center, chunkWidth, false);
    }

    private static WorldSurvey capture(ServerLevel level, Vec3 center, int chunkWidth, boolean includeLiving){
        if(!level.getServer().isSameThread()) throw new IllegalStateException("World surveys require the server thread");
        HologramRegion region = new HologramRegion(new ChunkPos(BlockPos.containing(center)), chunkWidth);
        Cache cache = LEVELS.computeIfAbsent(level, ignored -> new Cache());
        long tick = level.getGameTime();
        if(cache.tick != tick){ cache.tick = tick; cache.remaining = 32; cache.frames.clear(); cache.bodies = null; }
        long bodyRevision = com.rieno.gadgetsandgizmos.lib.physics.SableAssemblyTopologyInvalidation.revision(level);
        if(cache.bodyRevision != bodyRevision){
            cache.bodyRevision = bodyRevision; cache.bodies = null; cache.frames.clear();
        }
        FrameKey key = new FrameKey(region, includeLiving);
        WorldSurvey existing = cache.frames.get(key);
        if(existing != null) return existing;
        Terrain terrain = cache.regions.computeIfAbsent(region, Terrain::new);
        Map<Long, WorldSurvey.ColumnChunk> changed = null;
        for(ChunkPos pos : terrain.positions){
            var chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
            var entry = cache.chunks.get(pos.toLong());
            if(chunk == null){
                if(entry != null){ entry.close(); cache.chunks.remove(pos.toLong()); }
            }else if(entry == null || entry.source.get() != chunk){
                if(entry != null) entry.close();
                entry = new Entry(chunk, cache);
                cache.chunks.put(pos.toLong(), entry);
            }
            WorldSurvey.ColumnChunk next = chunk == null ? null : entry.publish(level, chunk, tick);
            if(terrain.chunks.get(pos.toLong()) != next){
                if(changed == null) changed = new LinkedHashMap<>(terrain.chunks);
                if(next == null) changed.remove(pos.toLong()); else changed.put(pos.toLong(), next);
            }
        }
        if(changed != null) terrain.chunks = Map.copyOf(changed);
        while(cache.chunks.size() > 2048){
            long expired = cache.chunks.keySet().iterator().next();
            cache.chunks.remove(expired).close();
            cache.regions.keySet().removeIf(value -> contains(value, new ChunkPos(expired)));
        }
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

    private record FrameKey(HologramRegion region, boolean living){}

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
        private final BitSet dirty = new BitSet(256);
        private final List<AutoCloseable> subscriptions = new ArrayList<>();
        private WorldSurvey.ColumnChunk published;

        private Entry(LevelChunk chunk, Cache owner){
            source = new WeakReference<>(chunk); this.owner = owner; pos = chunk.getPos();
            dirty.set(0, 256);
            for(var section : chunk.getSections()) subscriptions.add(BlockSectionChanges.listen(section, this));
        }

        @Override public void changed(int x, int z){
            boolean clean = dirty.isEmpty();
            if(x < 0 || z < 0) dirty.set(0, 256); else dirty.set((x & 15) * 16 + (z & 15));
            if(clean) owner.invalidateFrames(pos);
        }

        private WorldSurvey.ColumnChunk publish(ServerLevel level, LevelChunk chunk, long tick){
            if(!dirty.isEmpty()){
                // Newly discovered chunks are budgeted; edits to published columns are immediate deltas
                if(published == null){
                    if(owner.remaining <= 0) return null;
                    owner.remaining--;
                }
                var columns = published == null ? new ArrayList<WorldSurvey.Surface>(java.util.Collections.nCopies(256, null))
                        : new ArrayList<>(published.columns());
                boolean changed = published == null;
                for(int index = dirty.nextSetBit(0); index >= 0; index = dirty.nextSetBit(index + 1)){
                    int x = index / 16, z = index % 16;
                    int y = SurfaceHologramSampler.surfaceHeight(chunk, x, z, level.getMinBuildHeight());
                    BlockState state = chunk.getBlockState(new BlockPos(pos.getMinBlockX() + x, y, pos.getMinBlockZ() + z));
                    Map<String, String> properties = new LinkedHashMap<>();
                    state.getValues().forEach((property, value) -> properties.put(property.getName(), value.toString()));
                    var surface = new WorldSurvey.Surface(y, BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(), properties);
                    if(!surface.equals(columns.get(index))){ columns.set(index, surface); changed = true; }
                }
                if(changed) published = new WorldSurvey.ColumnChunk(pos.x, pos.z, tick, columns);
                dirty.clear();
            }
            if(published != null && tick - published.tick() >= 20){
                // Renew existing freshness metadata without sampling unchanged terrain
                published = new WorldSurvey.ColumnChunk(pos.x, pos.z, tick, published.columns());
            }
            return published;
        }

        private void close(){
            for(var subscription : subscriptions) try{ subscription.close(); }catch(Exception ignored){}
            subscriptions.clear();
        }
    }

    private static final class Cache{
        private long tick = Long.MIN_VALUE;
        private int remaining;
        private Map<UUID, WorldSurvey.Body> bodies;
        private long bodyRevision = Long.MIN_VALUE;
        private final Map<Long, Entry> chunks = new LinkedHashMap<>(256, 0.75F, true);
        private final Map<HologramRegion, Terrain> regions = new LinkedHashMap<>(16, .75F, true);
        private final Map<FrameKey, WorldSurvey> frames = new LinkedHashMap<>();
        private void invalidateFrames(ChunkPos pos){ frames.keySet().removeIf(key -> contains(key.region(), pos)); }
    }
}
