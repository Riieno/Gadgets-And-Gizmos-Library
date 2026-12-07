package com.rieno.gadgetsandgizmos.lib.navigation;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Exercise retained flight bypasses and fleet queue decisions with complete compound hull sweeps
public final class AutopilotAvoidanceChecks{
    private static int checks;
    private static final List<AABB> HULL = List.of(new AABB(-1, -1, -1, 1, 1, 1));

    public static void main(String[] args){
        terrain();
        verticalClimb();
        obstructedAltitude();
        progressiveTerrain();
        pendingLegs();
        stackedTraffic();
        staticBlocker();
        probeFairness();
        laneQueue();
        laneCaptureCancelsEscape();
        orderedMerge();
        sharedLaneIdentity();
        movingTarget();
        System.out.println("Autopilot avoidance checks passed: " + checks + " assertions");
    }

    private static void terrain(){
        Vec3 start = new Vec3(0, 64, 0), target = new Vec3(100, 64, 0);
        for(double height : new double[]{4, 16, 46}){
            var obstacles = obstacles(new AABB(18, 0, -512, 72, 64 + height, 512));
            var plan = ObstacleDetourPlanner.queue(request(start, target, 64));
            for(int tick = 0; !plan.finished() && tick < 2048; tick++)
                plan.advance((from, to) -> clear(from, to, obstacles), 3, () -> true);
            check(plan.finished() && !plan.waypoints().isEmpty(), "Small craft route over terrain " + height + " blocks tall");
            check(plan.rejoinsRoute(), "A complete terrain bypass rejoins its destination");
            verifyLegs(start, plan.waypoints(), obstacles);
            check(plan.waypoints().stream().anyMatch(point -> point.y > 64 + height + 1), "The whole hull clears the summit");
        }
    }

    private static void verticalClimb(){
        Vec3 start = new Vec3(0, 40, 0), target = new Vec3(0, 80, 0);
        var obstacles = obstacles(new AABB(-10, 55, -10, 10, 65, 10));
        var plan = ObstacleDetourPlanner.queue(request(start, target, 64));
        for(int tick = 0; !plan.finished() && tick < 2048; tick++) plan.advance((a, b) -> clear(a, b, obstacles), 4, () -> true);
        check(!plan.waypoints().isEmpty(), "Climb can sidestep a sublevel over its starting column");
        verifyLegs(start, plan.waypoints(), obstacles);
        check(plan.waypoints().getLast().equals(target), "Climb bypass reaches the requested Y level");
    }

    private static void progressiveTerrain(){
        Vec3 start = new Vec3(0, 64, 0), rejoin = new Vec3(40, 64, 0);
        var obstacles = obstacles(new AABB(15, 0, -512, 140, 88, 512));
        var plan = ObstacleDetourPlanner.queueProgressive(request(start, rejoin, 64));
        for(int tick = 0; !plan.finished() && tick < 2048; tick++) plan.advance((a, b) -> clear(a, b, obstacles), 4, () -> true);
        check(!plan.waypoints().isEmpty() && !plan.rejoinsRoute(), "A mountain extending beyond the local horizon permits verified forward progress");
        verifyLegs(start, plan.waypoints(), obstacles);
        check(plan.waypoints().getLast().x >= 40 && plan.waypoints().getLast().y > 89, "The partial route ends over the mountain in open space");
    }

    private static void obstructedAltitude(){
        Vec3 start = new Vec3(0, 40, 0), target = new Vec3(0, 60, 0);
        var obstacles = obstacles(new AABB(-10, 55, -10, 10, 65, 10));
        var plan = ObstacleDetourPlanner.queueProgressive(request(start, target, 64), point -> Math.abs(point.y - target.y) < 0.125D);
        for(int tick = 0; !plan.finished() && tick < 2048; tick++) plan.advance((a, b) -> clear(a, b, obstacles), 4, () -> true);
        check(!plan.waypoints().isEmpty(), "Climb can reach a Y plane even when its original X/Z point is inside another hull");
        verifyLegs(start, plan.waypoints(), obstacles);
        check(Math.abs(plan.waypoints().getLast().y - target.y) < 1.0E-6D,
                "An obstructed altitude goal permits a lateral offset at the requested Y level");
    }

    private static void pendingLegs(){
        Vec3 start = Vec3.ZERO, target = new Vec3(20, 0, 0);
        var obstacles = obstacles(new AABB(7, -3, -3, 12, 3, 3));
        var plan = ObstacleDetourPlanner.queue(request(start, target, 32));
        Map<String, Integer> calls = new HashMap<>();
        for(int tick = 0; !plan.finished() && tick < 4096; tick++) plan.advancePending((a, b) -> {
            int count = calls.merge(a + ":" + b, 1, Integer::sum);
            return count < 4 ? SablePathfinder.TraversalResult.PENDING
                    : clear(a, b, obstacles) ? SablePathfinder.TraversalResult.CLEAR : SablePathfinder.TraversalResult.BLOCKED;
        }, 3, () -> true);
        check(!plan.waypoints().isEmpty(), "Pending collision work retains and eventually completes the same bypass legs");
        verifyLegs(start, plan.waypoints(), obstacles);
    }

    private static void stackedTraffic(){
        UUID upper = id(1), lower = id(2);
        Vec3 upperPos = new Vec3(0, 10, 0), lowerPos = new Vec3(0, 4, 0);
        TrafficCoordinator coordinator = new TrafficCoordinator();
        for(int tick = 0; tick <= 30; tick++) coordinator.update(tick,
                List.of(vehicle(upper, upperPos, new Vec3(0, -10, 0), true, true, false),
                        vehicle(lower, lowerPos, lowerPos, true, false, false)), RouteTrafficPriority.Settings.DEFAULT, (id, a, b) -> TrafficCoordinator.Clearance.CLEAR);
        var motion = coordinator.directive(lower);
        check(motion.action() == TrafficCoordinator.Action.MOVE_ASIDE, "An idle lower ship clears a descending dock approach");
        check(coordinator.directive(upper).action() == TrafficCoordinator.Action.WAIT, "The top ship waits until the bottom hull is physically clear");
        check(Math.hypot(motion.motion().target().x, motion.motion().target().z) > 2, "A vertically stacked ship escapes sideways");
        lowerPos = motion.motion().target();
        coordinator.update(31, List.of(vehicle(upper, upperPos, new Vec3(0, -10, 0), true, true, false),
                vehicle(lower, lowerPos, lowerPos, true, false, false)), RouteTrafficPriority.Settings.DEFAULT, (id, a, b) -> TrafficCoordinator.Clearance.CLEAR);
        check(coordinator.directive(upper).action() == TrafficCoordinator.Action.FOLLOW, "The upper ship resumes once the lower hull clears its path");
    }

    private static void staticBlocker(){
        var coordinator = new TrafficCoordinator();
        UUID ship = id(1), obstacle = id(5);
        for(int tick = 0; tick <= 80 && coordinator.directive(ship).motion() == null; tick++) coordinator.update(tick,
                List.of(vehicle(ship, Vec3.ZERO, new Vec3(30, 0, 0), true, true, true),
                        vehicle(obstacle, new Vec3(7, 0, 0), new Vec3(7, 0, 0), false, false, false)),
                RouteTrafficPriority.Settings.DEFAULT, (id, a, b) -> TrafficCoordinator.Clearance.CLEAR);
        check(coordinator.directive(ship).action() == TrafficCoordinator.Action.MOVE_ASIDE, "An immovable ship makes the navigating ship seek open space");
    }

    private static void probeFairness(){
        var coordinator = new TrafficCoordinator();
        List<TrafficCoordinator.Vehicle> fleet = new ArrayList<>();
        for(int idx = 0; idx < 2; idx++){
            Vec3 pos = new Vec3(idx * 200, 0, 0);
            fleet.add(vehicle(id(idx * 2 + 1), pos, pos.add(30, 0, 0), true, true, true));
            fleet.add(vehicle(id(idx * 2 + 2), pos.add(7, 0, 0), pos.add(7, 0, 0), false, false, false));
        }
        Map<UUID, Integer> called = new HashMap<>();
        for(int tick = 0; tick <= 50; tick++) coordinator.update(tick, fleet, RouteTrafficPriority.Settings.DEFAULT, (id, a, b) -> {
            called.merge(id, 1, Integer::sum);
            return id.equals(id(1)) ? TrafficCoordinator.Clearance.PENDING : TrafficCoordinator.Clearance.CLEAR;
        });
        check(called.containsKey(id(1)) && called.containsKey(id(3)), "A pending exact scan cannot starve a separate blocked queue");
    }

    private static void laneQueue(){
        var coordinator = new TrafficCoordinator();
        UUID front = id(9), behind = id(1), obstacle = id(20);
        var lead = vehicle(front, Vec3.ZERO, new Vec3(40, 0, 0), true, true, true);
        var follower = vehicle(behind, new Vec3(-8, 0, 0), new Vec3(40, 0, 0), true, true, true);
        var fleet = List.of(new TrafficCoordinator.Vehicle(lead.participant(), true, true, true, new TrafficCoordinator.Lane("dock/lane", 20)),
                new TrafficCoordinator.Vehicle(follower.participant(), true, true, true, new TrafficCoordinator.Lane("dock/lane", 12)),
                vehicle(obstacle, new Vec3(7, 0, 0), new Vec3(7, 0, 0), false, false, false));
        for(int tick = 0; tick <= 100; tick++){
            coordinator.update(tick, fleet, RouteTrafficPriority.Settings.DEFAULT, (id, a, b) -> {
                check(!id.equals(behind) && !id.equals(front), "Lane vehicles delegate bypass geometry to their authored route planner");
                return TrafficCoordinator.Clearance.CLEAR;
            });
            check(coordinator.directive(behind).action() != TrafficCoordinator.Action.MOVE_ASIDE, "Lane followers retain queue order");
            check(coordinator.directive(behind).traffic().yield(), "Followers keep a stopping gap behind their lane leader");
            check(coordinator.directive(front).motion() == null, "The lane leader never detaches toward a free-space move-aside target");
        }
        check(coordinator.mayBypass(front) && !coordinator.mayBypass(behind), "Only the lead vehicle on this lane may bypass");
        var freeBlocker = vehicle(obstacle, new Vec3(7, 0, 0), new Vec3(7, 0, 0), true, false, false);
        var movableFleet = List.of(fleet.getFirst(), fleet.get(1), freeBlocker);
        coordinator.update(101, movableFleet, RouteTrafficPriority.Settings.DEFAULT, (id, a, b) -> TrafficCoordinator.Clearance.CLEAR);
        check(coordinator.directive(obstacle).action() == TrafficCoordinator.Action.MOVE_ASIDE,
                "A free ship can still move aside to unblock the lane leader");
        check(coordinator.directive(front).action() == TrafficCoordinator.Action.WAIT,
                "The lane leader waits on its authored lane while a free blocker clears it");
    }

    private static void laneCaptureCancelsEscape(){
        var coordinator = new TrafficCoordinator();
        UUID ship = id(1), obstacle = id(2);
        var free = vehicle(ship, Vec3.ZERO, new Vec3(40, 0, 0), true, true, true);
        var blocker = vehicle(obstacle, new Vec3(7, 0, 0), new Vec3(7, 0, 0), false, false, false);
        for(int tick = 0; tick <= 25; tick++) coordinator.update(tick, List.of(free, blocker),
                RouteTrafficPriority.Settings.DEFAULT, (id, a, b) -> TrafficCoordinator.Clearance.CLEAR);
        check(coordinator.directive(ship).action() == TrafficCoordinator.Action.MOVE_ASIDE,
                "Free transit can acquire an independent escape before lane capture");
        var captured = new TrafficCoordinator.Vehicle(free.participant(), true, true, true, new TrafficCoordinator.Lane("dock/lane", 20));
        coordinator.update(26, List.of(captured, blocker), RouteTrafficPriority.Settings.DEFAULT, (id, a, b) -> {
            throw new AssertionError("Captured lane travel must not queue a new free-space escape");
        });
        check(coordinator.directive(ship).motion() == null && coordinator.directive(ship).action() != TrafficCoordinator.Action.MOVE_ASIDE,
                "An existing escape is discarded as soon as the authored lane owns the ship");
        check(coordinator.mayBypass(ship), "Lane capture preserves the leader's permission to plan an ordered lane bypass");
        var immovable = new TrafficCoordinator.Vehicle(free.participant(), false, true, true);
        coordinator.update(27, List.of(immovable, blocker), RouteTrafficPriority.Settings.DEFAULT, (id, a, b) -> {
            throw new AssertionError("A schedule-owned hold cannot acquire an independent escape");
        });
        check(coordinator.directive(ship).motion() == null, "A host-owned queue hold retains its assigned target");
        var transition = new TrafficCoordinator();
        for(int tick = 0; tick <= 25; tick++) transition.update(tick, List.of(free, blocker),
                RouteTrafficPriority.Settings.DEFAULT, (id, a, b) -> TrafficCoordinator.Clearance.CLEAR);
        check(transition.directive(ship).motion() != null, "The ownership transition starts with a retained escape");
        transition.update(26, List.of(immovable, blocker), RouteTrafficPriority.Settings.DEFAULT, (id, a, b) -> {
            throw new AssertionError("An assigned queue hold cannot probe a replacement escape");
        });
        check(transition.directive(ship).motion() == null, "Taking ownership of an existing escape cancels it on the next fleet update");
    }

    private static void orderedMerge(){
        var spline = WaypointSpline.of(List.of(Vec3.ZERO, new Vec3(20, 0, 0), new Vec3(40, 0, 0)));
        var traversal = new SplineRouteTraversal(spline, false);
        check(!traversal.resumeAfterBypass(Vec3.ZERO, 1, 0.5D, 0.25D), "A lane cannot skip to a remote merge before reaching it");
        Vec3 merge = spline.segments().get(1).pointAtFraction(0.5D);
        check(traversal.resumeAfterBypass(merge, 1, 0.5D, 0.25D), "A validated bypass resumes the original ordered lane at its physical merge");
        check(!traversal.resumeAfterBypass(Vec3.ZERO, 0, 0, 0.25D), "Merging cannot reset the lane cursor backwards");
    }

    private static void sharedLaneIdentity(){
        var network = SplinePathNetwork.linear(List.of(Vec3.ZERO, new Vec3(20, 0, 0), new Vec3(40, 0, 0)));
        var front = new SplineRouteTraversal(WaypointSpline.of(List.of(Vec3.ZERO, new Vec3(20, 0, 0))), false);
        var behind = new SplineRouteTraversal(WaypointSpline.of(List.of(Vec3.ZERO, new Vec3(20, 0, 0), new Vec3(40, 0, 0))), false);
        front.update(new Vec3(12, 0, 0), 0.25D, 0.5D);
        behind.update(new Vec3(4, 0, 0), 0.25D, 0.5D);
        var first = DockTrafficGeometry.laneCursor(network, front).orElseThrow();
        var second = DockTrafficGeometry.laneCursor(network, behind).orElseThrow();
        check(first.pathId().equals(second.pathId()) && first.reversed() == second.reversed(),
                "Different connector route suffixes retain the same directed lane identity");
        check(first.progress() > second.progress(), "Lane progress keeps the physical front ship in charge of bypassing");
    }

    private static void movingTarget(){
        check(ObstacleDetourPlanner.compatibleTarget(Vec3.ZERO, new Vec3(100, 0, 0), new Vec3(110, 2, 5)),
                "A moving follow target does not reset an unfinished local bypass");
        check(!ObstacleDetourPlanner.compatibleTarget(Vec3.ZERO, new Vec3(100, 0, 0), new Vec3(-10, 0, 0)),
                "A follow target reversing direction cancels the stale bypass");
        check(!ObstacleDetourPlanner.compatibleTarget(Vec3.ZERO, new Vec3(100, 0, 0), Vec3.ZERO),
                "A follow target arriving beside the ship releases the old bypass");
    }

    private static ObstacleDetourPlanner.Request request(Vec3 start, Vec3 target, double maximum){
        return new ObstacleDetourPlanner.Request(start, target, target.subtract(start), 2.5D, 2.5D, maximum, true, true);
    }

    private static TrafficCoordinator.Vehicle vehicle(UUID id, Vec3 pos, Vec3 target, boolean movable, boolean blocked, boolean reroutable){
        return new TrafficCoordinator.Vehicle(new RouteTrafficPriority.Participant(id, pos, Vec3.ZERO, List.of(pos, target),
                SablePathfinder.RouteMode.FLIGHT, 1, 1, 2, HULL), movable, blocked, reroutable);
    }

    private static List<DockTrafficGeometry.Obstacle> obstacles(AABB... boxes){
        return List.of(new DockTrafficGeometry.Obstacle(id(100), List.of(boxes)));
    }

    private static boolean clear(Vec3 start, Vec3 end, List<DockTrafficGeometry.Obstacle> obstacles){
        return DockTrafficGeometry.blocker(List.of(start, end), HULL, obstacles) == null;
    }

    private static void verifyLegs(Vec3 start, List<Vec3> points, List<DockTrafficGeometry.Obstacle> obstacles){
        Vec3 cursor = start;
        for(Vec3 point : points){ check(clear(cursor, point, obstacles), "Every accepted bypass leg clears the full hull"); cursor = point; }
    }

    private static UUID id(long value){ return new UUID(0, value); }
    private static void check(boolean condition, String message){ if(!condition) throw new AssertionError(message); checks++; }
}
