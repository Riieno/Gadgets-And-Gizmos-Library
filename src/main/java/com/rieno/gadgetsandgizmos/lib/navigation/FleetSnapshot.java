package com.rieno.gadgetsandgizmos.lib.navigation;

import com.rieno.gadgetsandgizmos.lib.hologram.WorldSurvey;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Server-owned telemetry copied before a fleet planning job is submitted
public record FleetSnapshot(long tick, List<TrafficCoordinator.Vehicle> vehicles, Map<UUID, Telemetry> telemetry,
                            List<Dock> docks, Map<UUID, WorldSurvey> surveys, double minimumCruiseHeight){
    public FleetSnapshot(long tick, List<TrafficCoordinator.Vehicle> vehicles, Map<UUID, Telemetry> telemetry, List<Dock> docks, Map<UUID, WorldSurvey> surveys){
        this(tick, vehicles, telemetry, docks, surveys, 20);
    }
    public FleetSnapshot{
        vehicles = List.copyOf(vehicles);
        telemetry = Map.copyOf(telemetry);
        docks = List.copyOf(docks);
        surveys = Map.copyOf(surveys);
        minimumCruiseHeight = Double.isFinite(minimumCruiseHeight) ? Math.max(0, minimumCruiseHeight) : 20;
    }

    public record Fuel(double ratio, double remainingTicks, boolean infinite){
        public Fuel{
            ratio = Double.isFinite(ratio) ? Math.clamp(ratio, 0, 1) : 0;
            remainingTicks = Double.isNaN(remainingTicks) ? 0 : Math.max(0, remainingTicks);
        }
        public boolean canReach(double distance, double speed){
            return infinite || ratio >= 0.1D && remainingTicks * 0.9D >= distance / Math.max(0.05D, speed) * 20;
        }
        // Emergency service trips may use the cruising reserve while retaining an arrival margin
        public boolean canRefuel(double distance, double speed){
            return infinite || remainingTicks * 0.98D >= distance / Math.max(0.05D, speed) * 20;
        }
    }
    public record Telemetry(Vec3 position, Vec3 velocity, Vec3 heading, Vec3 orientation, Vec3 destination,
                            Fuel fuel, Set<UUID> ownedBodies, Set<UUID> refuelingDocks){
        public Telemetry(Vec3 position, Vec3 velocity, Vec3 heading, Vec3 orientation, Vec3 destination, Fuel fuel, Set<UUID> ownedBodies){
            this(position, velocity, heading, orientation, destination, fuel, ownedBodies, null);
        }
        public Telemetry{
            ownedBodies = Set.copyOf(ownedBodies);
            refuelingDocks = refuelingDocks == null ? null : Set.copyOf(refuelingDocks);
        }
        public double speed(){ return velocity.length(); }
    }
    public record QueueEntry(UUID vehicleId, long sequence, long queuedAt, boolean assigned, boolean committed){}

    // Resolve scheduler identities to the physical vehicles used by traffic planning
    public static List<QueueEntry> resolveQueue(List<QueueEntry> queue, Map<UUID, UUID> vehicles){
        return queue.stream().map(entry -> new QueueEntry(vehicles.getOrDefault(entry.vehicleId(), entry.vehicleId()),
                entry.sequence(), entry.queuedAt(), entry.assigned(), entry.committed())).toList();
    }

    public record Berth(String id, Vec3 position, Vec3 heading, Vec3 up, net.minecraft.world.phys.AABB bounds, boolean airborne){}
    public record Dock(UUID id, Vec3 position, Vec3 velocity, Vec3 heading, Set<String> capabilities,
                       List<QueueEntry> queue, int berths, List<Berth> geometry){
        public Dock(UUID id, Vec3 position, Vec3 velocity, Vec3 heading, Set<String> capabilities, List<QueueEntry> queue, int berths){
            this(id, position, velocity, heading, capabilities, queue, berths, List.of());
        }
        public Dock{ capabilities = Set.copyOf(capabilities); queue = List.copyOf(queue); geometry = List.copyOf(geometry); }
        public double congestion(){ return queue.size() / (double)Math.max(1, berths); }
    }
}
