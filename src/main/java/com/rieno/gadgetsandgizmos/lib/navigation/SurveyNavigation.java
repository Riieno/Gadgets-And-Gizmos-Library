package com.rieno.gadgetsandgizmos.lib.navigation;

import com.rieno.gadgetsandgizmos.lib.hologram.WorldSurvey;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// Pure geometry shared by worker traffic planning and the host's live pathfinder
public final class SurveyNavigation{
    private SurveyNavigation(){}

    public static boolean clear(WorldSurvey survey, List<AABB> hull, Set<UUID> owned, Vec3 start, Vec3 end, double speed){
        if(survey == null || hull == null || hull.isEmpty()) return false;
        Vec3 delta = end.subtract(start);
        int samples = Math.max(1, (int)Math.ceil(delta.length() * 2));
        if(samples > 1024) return false;
        for(AABB local : hull){
            double initial = survey.terrainHeight(local.move(start));
            for(int idx = 0; idx <= samples; idx++){
                double fraction = idx / (double)samples;
                AABB box = local.move(start.add(delta.scale(fraction)));
                double terrain = survey.terrainHeight(box);
                if(!Double.isFinite(terrain)) return false;
                // A craft already touching the surface may leave it by climbing
                if(box.minY < terrain + 0.5D && !(delta.y > 0 && terrain <= initial && box.minY >= local.minY + start.y)) return false;
            }
        }
        List<DockTrafficGeometry.Obstacle> obstacles = new ArrayList<>();
        List<AABB> initialBounds = hull.stream().map(box -> box.move(start)).toList();
        Vec3 direction = delta.normalize();
        double seconds = Math.min(3, delta.length() / Math.max(1, speed));
        for(var body : survey.sublevels().values()){
            if(owned.contains(body.id())) continue;
            AABB predicted = body.bounds().minmax(body.bounds().move(body.velocity().scale(seconds))).inflate(1);
            if(delta.lengthSqr() > 1.0E-8D
                    && com.rieno.gadgetsandgizmos.lib.physics.SubLevelParticleOcclusion.allowsOverlapDeparture(initialBounds, predicted, direction, delta.length())
                    && (com.rieno.gadgetsandgizmos.lib.physics.SubLevelParticleOcclusion.allowsOverlapDeparture(initialBounds, body.bounds(), direction, delta.length())
                    || DockTrafficGeometry.sweptIntersection(start, end, hull, Vec3.ZERO, Vec3.ZERO,
                    List.of(body.bounds()), 0).isEmpty())) continue;
            obstacles.add(new DockTrafficGeometry.Obstacle(body.id(), List.of(predicted)));
        }
        return DockTrafficGeometry.blocker(List.of(start, end), hull, obstacles) == null;
    }

    // Keep the whole craft above the observed terrain, releasing the floor near the final destination
    public static Vec3 cruiseTarget(WorldSurvey survey, Vec3 start, Vec3 destination, List<AABB> hull, double clearance, double releaseDistance){
        Vec3 horizontal = new Vec3(destination.x - start.x, 0, destination.z - start.z);
        if(clearance <= 0 || horizontal.length() <= releaseDistance) return destination;
        double distance = Math.min(32, horizontal.length() - releaseDistance);
        Vec3 direction = horizontal.normalize();
        double altitude = destination.y;
        for(double step = 0; step <= distance; step += 2){
            Vec3 point = start.add(direction.scale(step));
            for(AABB box : hull){
                double height = survey.terrainHeight(box.move(point));
                if(Double.isFinite(height)) altitude = Math.max(altitude, height + clearance - box.minY);
            }
        }
        return new Vec3(destination.x, altitude, destination.z);
    }

    // Choose a short lateral or elevated bypass by distance, climb energy and live congestion
    public static List<Vec3> bypass(WorldSurvey survey, TrafficCoordinator.Vehicle vehicle, FleetSnapshot.Telemetry telemetry,
                                    List<TrafficCoordinator.Vehicle> fleet){
        return bypass(survey, vehicle, telemetry, fleet, 20);
    }

    public static List<Vec3> bypass(WorldSurvey survey, TrafficCoordinator.Vehicle vehicle, FleetSnapshot.Telemetry telemetry,
                                    List<TrafficCoordinator.Vehicle> fleet, double minimumCruiseHeight){
        return bypass(survey, vehicle, telemetry, fleet, minimumCruiseHeight, List.of());
    }

    public static List<Vec3> bypass(WorldSurvey survey, TrafficCoordinator.Vehicle vehicle, FleetSnapshot.Telemetry telemetry,
                                    List<TrafficCoordinator.Vehicle> fleet, double minimumCruiseHeight,
                                    List<DockTrafficGeometry.Movement> reservations){
        var participant = vehicle.participant();
        Vec3 start = participant.position();
        Vec3 delta = telemetry.destination().subtract(start);
        if(delta.length() < 2) return List.of();
        Vec3 ahead = delta.normalize().scale(Math.min(32, delta.length()));
        Vec3 side = new Vec3(-ahead.z, 0, ahead.x).normalize();
        if(side.lengthSqr() < 0.1D) side = new Vec3(1, 0, 0);
        double width = Math.max(4, participant.clearanceRadius() * 2 + 2);
        double cruise = cruiseTarget(survey, start, new Vec3(telemetry.destination().x, start.y, telemetry.destination().z),
                participant.hull(), minimumCruiseHeight, 8).y;
        List<List<Vec3>> candidates = new ArrayList<>();
        for(double scale : new double[]{1, 2, 4}){
            for(Vec3 offset : List.of(side.scale(width * scale), side.scale(-width * scale),
                    new Vec3(0, Math.max(4, participant.verticalClearance() * 2 + 2) * scale, 0))){
                Vec3 first = start.add(offset), second = start.add(ahead).add(offset);
                candidates.add(List.of(new Vec3(first.x, Math.max(first.y, cruise), first.z),
                        new Vec3(second.x, Math.max(second.y, cruise), second.z), start.add(ahead)));
            }
        }
        return candidates.stream().filter(points -> {
            List<Vec3> route = new ArrayList<>(); route.add(start); route.addAll(points);
            if(!reservedClear(participant.vehicleId(), route, participant.hull(), reservations)) return false;
            Vec3 previous = start;
            double distance = 0;
            for(Vec3 point : points){
                if(!clear(survey, participant.hull(), telemetry.ownedBodies(), previous, point, participant.expectedSpeed())) return false;
                for(var other : fleet){
                    if(other.participant().vehicleId().equals(participant.vehicleId())) continue;
                    var body = other.participant();
                    List<Vec3> future = List.of(body.position(), body.position().add(body.velocity().scale(3)));
                    if(DockTrafficGeometry.routesConflict(List.of(previous, point), participant.hull(), future, body.hull())) return false;
                }
                distance += previous.distanceTo(point);
                previous = point;
            }
            return telemetry.fuel().canReach(distance + previous.distanceTo(telemetry.destination()), participant.expectedSpeed());
        }).min(Comparator.comparingDouble(points -> {
            double climb = Math.max(0, points.getFirst().y - start.y);
            return start.distanceTo(points.getFirst()) + points.getFirst().distanceTo(points.getLast()) + climb * 1.5D
                    + RouteTrafficPriority.routeOccupancyCost(points, fleet.stream().map(TrafficCoordinator.Vehicle::participant).toList(), participant.clearanceRadius());
        })).orElse(List.of());
    }

    public static boolean reservedClear(UUID owner, List<Vec3> route, List<AABB> hull, List<DockTrafficGeometry.Movement> reservations){
        for(var reserved : reservations) if(!reserved.owner().equals(owner)
                && DockTrafficGeometry.routesConflict(route, hull, reserved.controls(), reserved.hull())) return false;
        return true;
    }

    public static FleetSnapshot.Dock refuelingDock(FleetSnapshot snapshot, UUID vehicleId){
        var telemetry = snapshot.telemetry().get(vehicleId);
        if(telemetry == null) return null;
        double plannedSpeed = snapshot.vehicles().stream().filter(vehicle -> vehicle.participant().vehicleId().equals(vehicleId))
                .mapToDouble(vehicle -> vehicle.participant().expectedSpeed()).findFirst().orElse(1);
        double speed = Math.max(1, Math.max(telemetry.speed(), plannedSpeed));
        return snapshot.docks().stream().filter(dock -> dock.capabilities().contains("refuel"))
                .filter(dock -> telemetry.refuelingDocks() == null || telemetry.refuelingDocks().contains(dock.id()))
                .filter(dock -> telemetry.fuel().canRefuel(telemetry.position().distanceTo(dock.position()), speed))
                .min(Comparator.comparingDouble(dock -> telemetry.position().distanceTo(dock.position())
                        + dock.position().distanceTo(telemetry.destination()) + dock.congestion() * speed * 10)).orElse(null);
    }
}
