package com.rieno.gadgetsandgizmos.lib.discovery;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Predicate;

// Prepare terrain ahead of moving bodies without waiting for chunk generation
public final class MovingChunkResidency{
    private static final int TICKET_LIFETIME = 40;
    private static final TicketType<UUID> PREFETCH_TICKET = TicketType.create(
            "gadgetsngizmos_moving_terrain", Comparator.<UUID>naturalOrder(), TICKET_LIFETIME);
    private static final int MAX_CHUNKS = 256;
    private static final int REFRESH_TICKS = 28;
    private static final int PREDICTION_INTERVAL = 3;
    private static final int LOADED_RECHECK_TICKS = 8;
    private static final double LOOKAHEAD_SECONDS = 2.0D;
    private static final double MAX_LOOKAHEAD = 64.0D;
    private static final double TERRAIN_MARGIN = 16.0D;
    private static final Map<ServerLevel, LoadBudget> LEVEL_BUDGETS = new WeakHashMap<>();

    private MovingChunkResidency(){}

    // Describe a body's current world bounds and velocity in blocks per second
    public record Region(AABB bounds, Vec3 velocity){}

    // Create an independent terrain owner for one server level
    public static Lease lease(ServerLevel level){
        if(level == null) throw new IllegalArgumentException("A terrain lease requires a server level");
        return new Lease(level);
    }

    // Limit prediction and total residency even for oversized or invalid bodies
    static Set<ChunkPos> desiredChunks(Collection<Region> regions){
        Map<ChunkPos, Double> candidates = new LinkedHashMap<>();
        if(regions == null) return Set.of();
        for(Region region : regions){
            if(region == null || region.bounds() == null || region.velocity() == null) continue;
            AABB bounds = region.bounds();
            Vec3 velocity = region.velocity();
            if(!Double.isFinite(bounds.minX) || !Double.isFinite(bounds.maxX)
                    || !Double.isFinite(bounds.minZ) || !Double.isFinite(bounds.maxZ)
                    || !Double.isFinite(velocity.x) || !Double.isFinite(velocity.z)) continue;
            if(Math.abs(velocity.x) <= 0.05D && Math.abs(velocity.z) <= 0.05D) continue;
            double dx = Mth.clamp(velocity.x * LOOKAHEAD_SECONDS, -MAX_LOOKAHEAD, MAX_LOOKAHEAD);
            double dz = Mth.clamp(velocity.z * LOOKAHEAD_SECONDS, -MAX_LOOKAHEAD, MAX_LOOKAHEAD);
            int minX = Mth.floor(bounds.minX + Math.min(0.0D, dx) - TERRAIN_MARGIN) >> 4;
            int maxX = Mth.floor(bounds.maxX + Math.max(0.0D, dx) + TERRAIN_MARGIN) >> 4;
            int minZ = Mth.floor(bounds.minZ + Math.min(0.0D, dz) - TERRAIN_MARGIN) >> 4;
            int maxZ = Mth.floor(bounds.maxZ + Math.max(0.0D, dz) + TERRAIN_MARGIN) >> 4;
            long count = ((long)maxX - minX + 1L) * ((long)maxZ - minZ + 1L);
            if(count <= 0 || count > MAX_CHUNKS) continue;
            for(int x = minX; x <= maxX; x++){
                for(int z = minZ; z <= maxZ; z++){
                    double entry = sweptEntry(bounds, dx, dz, x, z);
                    if(Double.isFinite(entry)) candidates.merge(new ChunkPos(x, z), entry, Math::min);
                }
            }
            if(candidates.size() >= MAX_CHUNKS * 2) break;
        }
        Set<ChunkPos> desired = new LinkedHashSet<>();
        candidates.entrySet().stream().sorted(Map.Entry.comparingByValue()).limit(MAX_CHUNKS)
                .forEach(entry -> desired.add(entry.getKey()));
        return desired;
    }

    // Intersect the chunk with the actual swept footprint, so a diagonal flight does not load both empty corners.
    private static double sweptEntry(AABB bounds, double dx, double dz, int chunkX, int chunkZ){
        double nearX = chunkX * 16.0D - bounds.maxX - TERRAIN_MARGIN;
        double farX = (chunkX + 1) * 16.0D - bounds.minX + TERRAIN_MARGIN;
        double nearZ = chunkZ * 16.0D - bounds.maxZ - TERRAIN_MARGIN;
        double farZ = (chunkZ + 1) * 16.0D - bounds.minZ + TERRAIN_MARGIN;
        if((dx == 0 && (nearX > 0 || farX < 0)) || (dz == 0 && (nearZ > 0 || farZ < 0))) return Double.NaN;
        double enterX = dx == 0 ? 0 : Math.min(nearX / dx, farX / dx);
        double leaveX = dx == 0 ? 1 : Math.max(nearX / dx, farX / dx);
        double enterZ = dz == 0 ? 0 : Math.min(nearZ / dz, farZ / dz);
        double leaveZ = dz == 0 ? 1 : Math.max(nearZ / dz, farZ / dz);
        double enter = Math.max(0, Math.max(enterX, enterZ));
        return enter <= Math.min(1, Math.min(leaveX, leaveZ)) ? enter : Double.NaN;
    }

    // Bound work across all ships, including unfinished loads from earlier ticks.
    static final class LoadBudget{
        private static final int TICKET_WRITES = 12;
        private static final int NEW_LOADS = 3;
        private static final int IN_FLIGHT = 12;
        private static final int LOADED_CHECKS = 24;
        private final Map<ChunkPos, PendingLoad> loading = new LinkedHashMap<>();
        private long tick = Long.MIN_VALUE;
        private int writes, starts, checks;

        void begin(long now, Predicate<ChunkPos> loaded){
            if(tick == now) return;
            if(now < tick) loading.clear();
            tick = now;
            writes = starts = checks = 0;
            loading.entrySet().removeIf(entry -> now - entry.getValue().started() > TICKET_LIFETIME
                    || loaded.test(entry.getKey()));
        }

        boolean canInspect(){ return writes < TICKET_WRITES && starts < NEW_LOADS && checks < LOADED_CHECKS && loading.size() < IN_FLIGHT; }
        void inspected(){ checks++; }
        boolean pending(ChunkPos pos){ return loading.containsKey(pos); }

        boolean start(ChunkPos pos, UUID owner){
            if(writes >= TICKET_WRITES || starts >= NEW_LOADS || loading.size() >= IN_FLIGHT || pending(pos)) return false;
            loading.put(pos, new PendingLoad(owner, tick));
            starts++;
            writes++;
            return true;
        }

        boolean renew(){
            if(writes >= TICKET_WRITES) return false;
            writes++;
            return true;
        }

        void closed(UUID owner){ loading.values().removeIf(load -> load.owner().equals(owner)); }
        private record PendingLoad(UUID owner, long started){}
    }

    // Own only temporary full-chunk tickets; Sable controls physics and ticking
    public static final class Lease implements AutoCloseable{
        private final ServerLevel level;
        private final UUID owner = UUID.randomUUID();
        private final LoadBudget budget;
        private final Map<ChunkPos, Long> retained = new LinkedHashMap<>();
        private final Map<ChunkPos, Long> loadedUntil = new LinkedHashMap<>();
        private Set<ChunkPos> desired = Set.of();
        private long predictedAt = Long.MIN_VALUE;
        private boolean closed;

        private Lease(ServerLevel level){
            this.level = level;
            synchronized(LEVEL_BUDGETS){ budget = LEVEL_BUDGETS.computeIfAbsent(level, ignored -> new LoadBudget()); }
        }

        // Prioritize upcoming terrain. Tickets behind the ship expire at their original, staggered times.
        public void synchronize(Collection<Region> regions){
            if(closed) return;
            long tick = level.getGameTime();
            if(predictedAt == Long.MIN_VALUE || tick < predictedAt || tick - predictedAt >= PREDICTION_INTERVAL){
                if(tick < predictedAt) loadedUntil.clear();
                desired = desiredChunks(regions);
                loadedUntil.keySet().retainAll(desired);
                predictedAt = tick;
            }
            retained.entrySet().removeIf(entry -> tick < entry.getValue() || tick - entry.getValue() > TICKET_LIFETIME);
            if(desired.isEmpty()) return;
            var chunks = level.getChunkSource();
            budget.begin(tick, pos -> chunks.getChunkNow(pos.x, pos.z) != null);
            for(ChunkPos pos : desired){
                Long requested = retained.get(pos);
                if(requested != null){
                    // An unfinished load already has its own deadline in the shared queue.
                    if(tick - requested < REFRESH_TICKS || budget.pending(pos) || !budget.renew()) continue;
                }else{
                    if(!budget.canInspect() || budget.pending(pos) || tick < loadedUntil.getOrDefault(pos, Long.MIN_VALUE)) continue;
                    budget.inspected();
                    if(chunks.getChunkNow(pos.x, pos.z) != null){
                        loadedUntil.put(pos, tick + LOADED_RECHECK_TICKS);
                        continue;
                    }
                    if(!budget.start(pos, owner)) continue;
                }
                chunks.addRegionTicket(PREFETCH_TICKET, pos, 0, owner);
                retained.put(pos, tick);
            }
        }

        // Release terrain without removing another ship, player or loader's tickets
        @Override public void close(){
            if(closed) return;
            var chunks = level.getChunkSource();
            for(ChunkPos pos : retained.keySet()) chunks.removeRegionTicket(PREFETCH_TICKET, pos, 0, owner);
            budget.closed(owner);
            retained.clear();
            loadedUntil.clear();
            desired = Set.of();
            closed = true;
        }
    }
}
