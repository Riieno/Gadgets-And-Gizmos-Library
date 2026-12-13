package com.rieno.gadgetsandgizmos.lib.navigation;

import com.rieno.gadgetsandgizmos.lib.shipping.ShipDockScheduler.RequestKey;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// Own dock lane admission and retain the assigned geometry independently from ship steering
public final class DockLaneAssignments{
    private final Map<RequestKey, Lease> leases = new HashMap<>();
    private final Map<RequestKey, List<AABB>> occupiedHulls = new HashMap<>();
    private final java.util.function.Consumer<UUID> changed;
    private long nextExpiry = Long.MAX_VALUE;
    private long lastExpiry = Long.MIN_VALUE;

    public DockLaneAssignments(){ this(ignored -> {}); }
    public DockLaneAssignments(java.util.function.Consumer<UUID> changed){ this.changed = java.util.Objects.requireNonNull(changed); }

    // Check the next lease deadline without rescanning active lanes on every tick
    public synchronized void expire(long tick, java.util.function.Predicate<RequestKey> active){
        if(tick >= lastExpiry && tick < nextExpiry) return;
        lastExpiry = tick;
        java.util.Set<UUID> expired = new java.util.HashSet<>();
        leases.entrySet().removeIf(entry -> {
            if(tick >= entry.getValue().tick() && tick - entry.getValue().tick() <= 100) return false;
            if(active.test(entry.getKey())){ entry.setValue(entry.getValue().seen(tick)); return false; }
            occupiedHulls.remove(entry.getKey());
            expired.add(entry.getValue().dock()); return true;
        });
        nextExpiry = Long.MAX_VALUE;
        for(Lease lease : leases.values()) nextExpiry = Math.min(nextExpiry, lease.tick() + 101);
        expired.forEach(changed);
    }

    private void put(RequestKey owner, Lease lease){
        Lease previous = leases.put(owner, lease);
        nextExpiry = Math.min(nextExpiry, lease.tick() + 101);
        if(previous == null || !previous.dock().equals(lease.dock()) || previous.departing() != lease.departing()
                || !previous.controls().equals(lease.controls())){
            if(previous != null && !previous.dock().equals(lease.dock())) changed.accept(previous.dock());
            changed.accept(lease.dock());
        }
    }

    public record Assignment(UUID dockId, UUID laneId, boolean departing, List<Vec3> controls){
        public Assignment{ controls = List.copyOf(controls); }
    }

    // Traffic coordinators consume the dock's stable lane identity and assigned route
    public synchronized Optional<Assignment> assignment(RequestKey owner){
        Lease lease = leases.get(owner);
        return lease == null ? Optional.empty() : Optional.of(new Assignment(lease.dock(), lease.laneId(), lease.departing(), lease.controls()));
    }

    // Report a usable lane without reserving speculative berth candidates
    public synchronized DockTrafficGeometry.Assessment preview(RequestKey owner, UUID dock, DockingApproachPath path,
            Vec3 tip, Vec3 facing, Vec3 up, Vec3 position, List<AABB> hull,
            Collection<DockTrafficGeometry.Obstacle> obstacles, DockTrafficGeometry.Traffic traffic, long tick){
        Lease retained = leases.get(owner);
        if(retained != null && retained.dock().equals(dock) && !retained.departing()){
            List<Vec3> controls = retained.controls(tip, facing, up);
            UUID blocker = DockTrafficGeometry.blocker(controls, hull, obstacles);
            if(retained.committed() || blocker == null && DockTrafficGeometry.trafficCost(controls, hull, traffic) == 0)
                return new DockTrafficGeometry.Assessment(controls, path.distance(), blocker);
        }
        return DockTrafficGeometry.assessLane(path, tip, facing, up, position, hull,
                obstacles(owner, dock, obstacles), traffic);
    }

    // Assign from every configured lane, then keep that assignment until completion or cancellation
    public synchronized DockTrafficGeometry.Assessment approach(RequestKey owner, UUID dock, DockingApproachPath path,
            Vec3 tip, Vec3 facing, Vec3 up, Vec3 position, List<AABB> hull,
            Collection<DockTrafficGeometry.Obstacle> obstacles, DockTrafficGeometry.Traffic traffic, boolean committed, long tick){
        return approach(owner, dock, path, tip, facing, up, position, hull, obstacles, traffic, committed, tick, null);
    }

    // A native hull lets extra lanes remain available until a ship physically enters them
    public synchronized DockTrafficGeometry.Assessment approach(RequestKey owner, UUID dock, DockingApproachPath path,
            Vec3 tip, Vec3 facing, Vec3 up, Vec3 position, List<AABB> hull,
            Collection<DockTrafficGeometry.Obstacle> obstacles, DockTrafficGeometry.Traffic traffic, boolean committed, long tick,
            List<AABB> worldHull){
        DockTrafficGeometry.Assessment selected = preview(owner, dock, path, tip, facing, up, position, hull, obstacles, traffic, tick);
        Lease retained = leases.get(owner);
        if(retained != null && retained.dock().equals(dock) && !retained.departing()
                && selected.controls().equals(retained.controls(tip, facing, up))){
            put(owner, new Lease(dock, retained.laneId(), new Frame(tip, facing, up), selected.controls(), hull, null, false,
                    retained.committed() || committed, tick, retained.extra(), retained.laneControls().stream()
                            .map(point -> retained.frame().move(point, new Frame(tip, facing, up))).toList()));
            if(worldHull != null) observeHull(owner, worldHull);
            return selected;
        }
        if(selected.reachable() && selected.blocker() == null){
            install(owner, lease(dock, path, tip, facing, up, selected.controls(), hull, null, false, committed, tick), worldHull);
        }
        return selected;
    }

    // Reserve a departure lane at the dock before its connector is released
    public synchronized Optional<DockingDeparturePlan> departure(RequestKey owner, UUID dock, DockingApproachPath path,
            Vec3 tip, Vec3 facing, Vec3 up, Vec3 arrival, List<AABB> hull,
            Collection<DockTrafficGeometry.Obstacle> obstacles, DockTrafficGeometry.Traffic traffic, double braking, long tick){
        return departure(owner, dock, path, tip, facing, up, arrival, hull, obstacles, traffic, braking, tick, null);
    }

    public synchronized Optional<DockingDeparturePlan> departure(RequestKey owner, UUID dock, DockingApproachPath path,
            Vec3 tip, Vec3 facing, Vec3 up, Vec3 arrival, List<AABB> hull,
            Collection<DockTrafficGeometry.Obstacle> obstacles, DockTrafficGeometry.Traffic traffic, double braking, long tick,
            List<AABB> worldHull){
        if(worldHull != null) observeHull(owner, worldHull);
        Lease retained = leases.get(owner);
        var occupied = obstacles(owner, dock, obstacles);
        if(retained != null && retained.dock().equals(dock) && retained.departing()){
            var plan = new DockingDeparturePlan(tip, facing.normalize(), up,
                    retained.frame().move(retained.clearance(), new Frame(tip, facing, up)), retained.controls(tip, facing, up));
            boolean blocked = plan.departureBlocker(hull, occupied, traffic, braking) != null;
            if(retained.committed()){
                if(blocked) return Optional.empty();
                put(owner, retained.seen(tick));
                return Optional.of(plan);
            }
            if(!blocked && DockTrafficGeometry.trafficCost(plan.exitControls(), hull, traffic) == 0){
                put(owner, retained.seen(tick));
                return Optional.of(plan);
            }
        }
        var selected = DockingDeparturePlan.selectReady(path, tip, facing, up, arrival, hull, occupied, traffic, braking);
        selected.ifPresent(plan -> install(owner, lease(dock, path, tip, facing, up, plan.exitControls(), hull,
                plan.clearancePoint(), true, false, tick), worldHull));
        return selected;
    }

    public synchronized void retain(RequestKey owner, boolean committed, long tick){
        Lease lease = leases.get(owner);
        if(lease != null) put(owner, new Lease(lease.dock(), lease.laneId(), lease.frame(), lease.controls(), lease.hull(),
                lease.clearance(), lease.departing(), lease.committed() || committed, tick, lease.extra(), lease.laneControls()));
    }

    // Movement, displacement and cancellation all use the same actual occupied geometry
    public synchronized void observeHull(RequestKey owner, List<AABB> worldHull){
        Lease lease = leases.get(owner);
        if(lease == null) return;
        if(lease.extra() && !overlapsLane(lease, worldHull)){ release(owner); return; }
        occupiedHulls.put(owner, List.copyOf(worldHull));
    }

    private void install(RequestKey owner, Lease lease, List<AABB> worldHull){
        if(worldHull != null && lease.extra() && !overlapsLane(lease, worldHull)){ release(owner); return; }
        put(owner, lease);
        if(worldHull != null) observeHull(owner, worldHull);
    }

    private static boolean overlapsLane(Lease lease, List<AABB> worldHull){
        if(worldHull.isEmpty()) return false;
        for(AABB occupied : worldHull) for(AABB hull : lease.hull()){
            AABB expanded = new AABB(occupied.minX - hull.maxX, occupied.minY - hull.maxY, occupied.minZ - hull.maxZ,
                    occupied.maxX - hull.minX, occupied.maxY - hull.minY, occupied.maxZ - hull.minZ);
            for(int idx = 1; idx < lease.laneControls().size(); idx++)
                if(com.rieno.gadgetsandgizmos.lib.geometry.BoxSegmentIntersection.intersects(expanded,
                        lease.laneControls().get(idx-1), lease.laneControls().get(idx))) return true;
        }
        return false;
    }

    private static Lease lease(UUID dock, DockingApproachPath path, Vec3 tip, Vec3 facing, Vec3 up,
            List<Vec3> controls, List<AABB> hull, Vec3 clearance, boolean departing, boolean committed, long tick){
        UUID laneId = laneId(path, tip, facing, up, controls);
        var network = path.worldLaneLayout(tip, facing, up);
        boolean extra = DockingApproachLanes.laneIndex(network, laneId) > 0;
        List<Vec3> lane = extra ? network.spline(laneId).waypoints() : controls;
        return new Lease(dock, laneId, new Frame(tip, facing, up), controls, hull, clearance, departing, committed, tick, extra, lane);
    }

    public synchronized void release(RequestKey owner){
        Lease previous = leases.remove(owner);
        occupiedHulls.remove(owner);
        if(previous != null) changed.accept(previous.dock());
    }
    public synchronized void clear(){
        var docks = leases.values().stream().map(Lease::dock).distinct().toList();
        leases.clear(); occupiedHulls.clear(); nextExpiry = Long.MAX_VALUE;
        docks.forEach(changed);
    }

    private List<DockTrafficGeometry.Obstacle> obstacles(RequestKey owner, UUID dock, Collection<DockTrafficGeometry.Obstacle> live){
        List<DockTrafficGeometry.Obstacle> result = new ArrayList<>(live);
        for(var entry : leases.entrySet()){
            Lease lease = entry.getValue();
            if(entry.getKey().equals(owner) || !lease.dock().equals(dock)) continue;
            List<AABB> occupied = occupiedHulls.get(entry.getKey());
            if(occupied != null && !occupied.isEmpty())
                result.add(new DockTrafficGeometry.Obstacle(entry.getKey().ownerId(), occupied));
        }
        return result;
    }

    private static UUID laneId(DockingApproachPath path, Vec3 tip, Vec3 facing, Vec3 up, List<Vec3> controls){
        WaypointSpline spline = WaypointSpline.of(controls);
        if(spline.isEmpty()) return new UUID(0, 0);
        return DockTrafficGeometry.laneCursor(path.worldLaneLayout(tip, facing, up), new SplineRouteTraversal(spline, false))
                .map(DockTrafficGeometry.LaneCursor::pathId).orElseGet(() -> UUID.nameUUIDFromBytes(
                        controls.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    private record Lease(UUID dock, UUID laneId, Frame frame, List<Vec3> controls, List<AABB> hull, Vec3 clearance, boolean departing, boolean committed, long tick,
            boolean extra, List<Vec3> laneControls){
        private Lease{ controls = List.copyOf(controls); hull = List.copyOf(hull); laneControls = List.copyOf(laneControls); }
        private Lease seen(long tick){ return new Lease(dock, laneId, frame, controls, hull, clearance, departing, committed, tick, extra, laneControls); }
        private List<Vec3> controls(Vec3 tip, Vec3 facing, Vec3 up){
            Frame next = new Frame(tip, facing, up);
            return controls.stream().map(point -> frame.move(point, next)).toList();
        }
    }

    private record Frame(Vec3 tip, Vec3 facing, Vec3 up){
        private Vec3 vertical(){ return up.subtract(facing.normalize().scale(up.dot(facing.normalize()))).normalize(); }
        private Vec3 side(){ return facing.normalize().cross(vertical()).normalize(); }
        private Vec3 move(Vec3 point, Frame next){
            if(equals(next)) return point;
            Vec3 offset = point.subtract(tip);
            return next.tip().add(next.side().scale(offset.dot(side())))
                    .add(next.vertical().scale(offset.dot(vertical())))
                    .add(next.facing().normalize().scale(offset.dot(facing.normalize())));
        }
    }
}
