package com.rieno.gadgetsandgizmos.lib.discovery;

import com.rieno.gadgetsandgizmos.lib.util.ServerTickEndTasks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Predicate;

// Prepare terrain ahead of moving bodies without waiting for chunk generation
public final class MovingChunkResidency{
    private static final int TICKET_LIFETIME = 80;
    private static final TicketType<UUID> PREFETCH_TICKET = TicketType.create(
            "gadgetsngizmos_moving_terrain", Comparator.<UUID>naturalOrder(), TICKET_LIFETIME);
    private static final int REFRESH_TICKS = 56;
    private static final int PREDICTION_INTERVAL = 3;
    private static final int LOADED_RECHECK_TICKS = 12;
    private static final Map<ServerLevel, LoadBudget> LEVEL_BUDGETS = new WeakHashMap<>();

    private MovingChunkResidency(){}

    // Describe a body's current world bounds and velocity in blocks per second
    public record Region(AABB bounds, Vec3 velocity){}

    public record TrackedRegion(UUID id, Region region, boolean priority){}

    // Create an independent terrain owner for one server level
    public static Lease lease(ServerLevel level){
        if(level == null) throw new IllegalArgumentException("A terrain lease requires a server level");
        return new Lease(level);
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
        private double latencyTicks = 30.0D;
        private double mspt;

        void begin(long now, double averageMspt, Predicate<ChunkPos> loaded){
            if(tick == now) return;
            if(now < tick){
                loading.clear();
                latencyTicks = 30.0D;
            }
            tick = now;
            mspt = averageMspt;
            writes = starts = checks = 0;
            loading.entrySet().removeIf(entry -> {
                long elapsed = now - entry.getValue().started();
                if(elapsed > TICKET_LIFETIME) return true;
                if(!loaded.test(entry.getKey())) return false;
                latencyTicks += (elapsed - latencyTicks) * (elapsed > latencyTicks ? 0.25D : 0.0625D);
                return true;
            });
        }

        double lookaheadSeconds(){
            if(mspt >= 40.0D) return 1.5D;
            double seconds = Math.clamp(latencyTicks / 20.0D + 1.0D, 1.5D, 4.5D);
            return mspt < 25.0D ? seconds + 0.5D : seconds;
        }

        private boolean canStart(boolean imminent){
            if(writes >= TICKET_WRITES || starts >= NEW_LOADS || loading.size() >= IN_FLIGHT) return false;
            if(imminent) return true;
            if(mspt >= 40.0D) return starts < 1 && loading.size() < 4;
            if(mspt >= 25.0D) return starts < 2 && loading.size() < 8;
            return loading.size() < IN_FLIGHT - 2;
        }

        boolean canInspect(boolean imminent){ return checks < LOADED_CHECKS && canStart(imminent); }
        void inspected(){ checks++; }
        boolean pending(ChunkPos pos){ return loading.containsKey(pos); }

        boolean start(ChunkPos pos, UUID owner, boolean imminent){
            if(!canStart(imminent) || pending(pos)) return false;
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
        private final MovingChunkPrediction prediction = new MovingChunkPrediction();
        private List<MovingChunkPrediction.Target> desired = List.of();
        private long predictedAt = Long.MIN_VALUE;
        private boolean closed;

        private Lease(ServerLevel level){
            this.level = level;
            synchronized(LEVEL_BUDGETS){ budget = LEVEL_BUDGETS.computeIfAbsent(level, ignored -> new LoadBudget()); }
        }

        public void synchronize(Collection<Region> regions){
            synchronizeTracked(regions == null ? List.of() : regions.stream()
                    .map(region -> new TrackedRegion(null, region, false)).toList());
        }

        public void synchronizeTracked(Collection<TrackedRegion> regions){
            if(closed) return;
            long tick = level.getGameTime();
            var chunks = level.getChunkSource();
            budget.begin(tick, level.getServer().getAverageTickTimeNanos() / 1_000_000.0D,
                    pos -> chunks.getChunkNow(pos.x, pos.z) != null);
            retained.entrySet().removeIf(entry -> tick < entry.getValue() || tick - entry.getValue() > TICKET_LIFETIME);
            if(regions == null || regions.isEmpty()){
                desired = List.of();
                predictedAt = Long.MIN_VALUE;
                loadedUntil.clear();
                return;
            }
            if(predictedAt == Long.MIN_VALUE || tick < predictedAt || tick - predictedAt >= PREDICTION_INTERVAL){
                if(tick < predictedAt) loadedUntil.clear();
                desired = prediction.predict(regions, tick, budget.lookaheadSeconds());
                loadedUntil.values().removeIf(expiry -> expiry <= tick);
                predictedAt = tick;
            }
            if(desired.isEmpty()) return;
            int firstLater = submit(tick, 0, true);
            if(firstLater < desired.size() && budget.canInspect(false)){
                ServerTickEndTasks.schedule(level.getServer(), this, () -> {
                    if(!closed && level.getGameTime() == tick && budget.canInspect(false)) submit(tick, firstLater, false);
                });
            }
        }

        private int submit(long tick, int index, boolean imminent){
            var chunks = level.getChunkSource();
            for(; index < desired.size(); index++){
                var target = desired.get(index);
                if(target.imminent() != imminent) break;
                ChunkPos pos = target.pos();
                Long requested = retained.get(pos);
                if(requested != null){
                    if(tick - requested < REFRESH_TICKS || budget.pending(pos) || !budget.renew()) continue;
                }else{
                    if(!budget.canInspect(imminent) || budget.pending(pos)
                            || tick < loadedUntil.getOrDefault(pos, Long.MIN_VALUE)) continue;
                    budget.inspected();
                    if(chunks.hasChunk(pos.x, pos.z)){
                        loadedUntil.put(pos, tick + LOADED_RECHECK_TICKS);
                        continue;
                    }
                    if(!budget.start(pos, owner, imminent)) continue;
                }
                chunks.addRegionTicket(PREFETCH_TICKET, pos, 0, owner);
                retained.put(pos, tick);
            }
            return index;
        }

        // Release terrain without removing another ship, player or loader's tickets
        @Override public void close(){
            if(closed) return;
            var chunks = level.getChunkSource();
            ServerTickEndTasks.cancel(level.getServer(), this);
            for(ChunkPos pos : retained.keySet()) chunks.removeRegionTicket(PREFETCH_TICKET, pos, 0, owner);
            budget.closed(owner);
            retained.clear();
            loadedUntil.clear();
            desired = List.of();
            closed = true;
        }
    }
}
