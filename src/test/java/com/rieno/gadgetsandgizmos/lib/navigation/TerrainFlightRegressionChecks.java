package com.rieno.gadgetsandgizmos.lib.navigation;

import com.rieno.gadgetsandgizmos.lib.hologram.HologramRegion;
import com.rieno.gadgetsandgizmos.lib.hologram.WorldSurvey;
import com.rieno.gadgetsandgizmos.lib.physics.SubLevelParticleOcclusion;
import com.rieno.gadgetsandgizmos.lib.scm.ScmDockingNavigation;
import com.rieno.gadgetsandgizmos.lib.scm.ScmCommandRouting;
import com.rieno.gadgetsandgizmos.lib.scm.ScmNavigationSpeed;
import com.rieno.gadgetsandgizmos.lib.scm.ScmSpeedLimit;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntBinaryOperator;

public final class TerrainFlightRegressionChecks{
    private static final List<AABB> HULL = List.of(new AABB(-3, -2, -3, 3, 4, 3));
    private TerrainFlightRegressionChecks(){}

    public static void main(String[] args) throws Exception{
        com.rieno.gadgetsandgizmos.lib.hologram.TerrainColumnHeightChecks.run();
        com.rieno.gadgetsandgizmos.lib.discovery.MovingChunkResidencyChecks.run();
        ridgeLookahead();
        heavyShipSlowsBeforeRidge();
        heavyShipCrossesRidge();
        preferredCruiseHeightDoesNotStopClearFlight();
        unknownTerrain();
        groundContact();
        slowBypassProgress();
        percentages();
        terrainDoesNotBecomeTraffic();
        bypassMustRejoin();
        System.out.println("All terrain flight and docking regression checks passed.");
    }

    private static WorldSurvey survey(IntBinaryOperator height){
        Map<Long, WorldSurvey.ColumnChunk> chunks = new HashMap<>();
        for(int x = -5; x <= 12; x++) for(int z = -5; z <= 5; z++){
            List<WorldSurvey.Surface> columns = new ArrayList<>();
            for(int localX = 0; localX < 16; localX++) for(int localZ = 0; localZ < 16; localZ++)
                columns.add(new WorldSurvey.Surface(height.applyAsInt(x * 16 + localX, z * 16 + localZ), "minecraft:stone", Map.of()));
            chunks.put(ChunkPos.asLong(x, z), new WorldSurvey.ColumnChunk(x, z, 0, columns));
        }
        return new WorldSurvey(0, new HologramRegion(new ChunkPos(0, 0), 31), chunks, Map.of(), Map.of());
    }

    private static TerrainFlightNavigation.Motion motion(double climb){
        return new TerrainFlightNavigation.Motion(new Vec3(28, 0, 0), 28, climb, 9.81D, 4);
    }

    private static void ridgeLookahead(){
        var terrain = survey((x, z) -> x >= 70 && x <= 85 ? 105 : 63);
        var start = new Vec3(0, 90, 0);
        var destination = new Vec3(180, 90, 0);
        var plan = TerrainFlightNavigation.plan(terrain, start, destination, HULL, motion(1), 20, 16);
        require(plan.lookahead() > 70, "The horizon did not cover a ridge beyond the old 32-block probe");
        require(plan.target().y >= 128, "The hull was not raised above the ridge: " + plan);
        require(plan.terrainFollowing(), "The main flight controller would skip the terrain correction");
        require(TerrainFlightNavigation.surveyWidth(motion(1), 20, HULL) > 9, "The survey did not cover the longer horizon");
    }

    private static void heavyShipSlowsBeforeRidge(){
        var terrain = survey((x, z) -> x >= 64 && x <= 90 ? 105 : 63);
        var start = new Vec3(0, 90, 0);
        var destination = new Vec3(180, 90, 0);
        var light = TerrainFlightNavigation.plan(terrain, start, destination, HULL,
                new TerrainFlightNavigation.Motion(Vec3.ZERO, 28, 12, 9.81D, 4), 20, 16);
        var heavy = TerrainFlightNavigation.plan(terrain, start, destination, HULL,
                new TerrainFlightNavigation.Motion(Vec3.ZERO, 28, .2D, 9.81D, 4), 20, 16);
        require(heavy.speedLimit() < light.speedLimit(), "Payload-dependent climb authority did not reduce approach speed");
        require(heavy.speedLimit() > 0 && heavy.target().y >= 128, "The heavy ship lost its feasible climb");
        var falling = new TerrainFlightNavigation.Motion(new Vec3(0, -3, 0), 28, 0.2D, 9.81D, 4);
        var descent = TerrainFlightNavigation.plan(terrain, start, destination, HULL, falling, 20, 16);
        require(descent.speedLimit() < heavy.speedLimit(), "Arresting descent was omitted from climb time");
    }

    private static void unknownTerrain(){
        var terrain = survey((x, z) -> 63);
        var empty = new WorldSurvey(0, terrain.region(), Map.of(), Map.of(), Map.of());
        var start = new Vec3(0, 90, 0);
        var destination = new Vec3(180, 90, 0);
        var plan = TerrainFlightNavigation.plan(empty, start, destination, HULL, motion(1), 20, 16);
        require(!plan.complete() && plan.speedLimit() == 0, "Unobserved terrain was treated as clear air");
        Map<Long, WorldSurvey.ColumnChunk> nearby = new HashMap<>(terrain.chunks());
        nearby.keySet().removeIf(key -> new ChunkPos(key).x >= 4);
        plan = TerrainFlightNavigation.plan(new WorldSurvey(0, terrain.region(), nearby, Map.of(), Map.of()),
                start, destination, HULL, motion(1), 20, 16);
        require(!plan.complete() && plan.speedLimit() > 0 && plan.speedLimit() < 28,
                "The loaded approach should remain usable while braking before unknown chunks: " + plan);
    }

    private static void preferredCruiseHeightDoesNotStopClearFlight(){
        var terrain = survey((x, z) -> 71);
        var destination = new Vec3(2000, 65.5D, 0);
        var flight = new TerrainFlightNavigation.Motion(new Vec3(55, 0, 0), 150, 26, 11, 16);
        for(double height : new double[]{93.94D, 93.96D, 94.02D, 93.5D, 90}){
            var start = new Vec3(0, height, 0);
            var plan = TerrainFlightNavigation.plan(terrain, start, destination, HULL, flight, 20, 16);
            require(plan.speedLimit() > 40, "Preferred cruise clearance braked clear flight: " + plan);
            require(plan.target().x > 0, "A cruise-height correction pinned horizontal movement: " + plan);
        }
        var riseAhead = survey((x, z) -> x >= 60 ? 76 : 71);
        var plan = TerrainFlightNavigation.plan(riseAhead, new Vec3(0, 93.94D, 0), destination, HULL, flight, 20, 16);
        require(plan.target().y > 94, "Preferred clearance stopped guiding a proactive climb");
        require(plan.speedLimit() > 40 && plan.target().x > 0, "A rise below the hull was treated as an imminent collision");
    }

    private static void heavyShipCrossesRidge(){
        var terrain = survey((x, z) -> x >= 140 && x <= 150 ? 105 : 63);
        Vec3 position = new Vec3(0, 90, 0), velocity = new Vec3(28, 0, 0);
        Vec3 destination = new Vec3(185, 90, 0);
        boolean arrived = false;
        for(int tick = 0; tick < 6000; tick++){
            double braking = position.y > destination.y ? .2D : 4;
            double speed = Math.min(28, ScmNavigationSpeed.requestedSpeed(1, position.distanceTo(destination), .25D, .35D, braking));
            var flight = new TerrainFlightNavigation.Motion(velocity, speed, .2D, 9.81D, 4);
            var plan = TerrainFlightNavigation.plan(terrain, position, destination, HULL, flight, 20, 16);
            Vec3 target = plan.terrainFollowing() ? plan.target() : destination;
            Vec3 desired = target.subtract(position).normalize().scale(Math.min(speed, plan.speedLimit()));
            Vec3 acceleration = new Vec3(Math.clamp((desired.x - velocity.x) / .35D, -4, 4),
                    Math.clamp((desired.y - velocity.y) / .35D, -9.81D, .2D), 0);
            velocity = velocity.add(acceleration.scale(.05D));
            position = position.add(velocity.scale(.05D));
            double surface = terrain.terrainHeight(HULL.getFirst().move(position));
            require(position.y - 2 >= surface - .01D, "Heavy ship reached the ridge before gaining height: " + position);
            require(position.y < 145, "Terrain recovery climbed without a fixed terrain target: " + position);
            if(position.distanceTo(destination) <= .3D && velocity.length() < .2D){ arrived = true; break; }
        }
        require(arrived, "Heavy ship failed to cross the ridge and resume its destination: " + position);
    }

    private static void groundContact(){
        var terrain = survey((x, z) -> 63);
        var plan = TerrainFlightNavigation.plan(terrain, new Vec3(0, 66, 0), new Vec3(10, 66, 0), HULL, motion(1), 0, 16);
        require(!plan.terrainFollowing() && plan.target().y == 66, "A physically clear supported berth demanded a climb");
        var bounds = SubLevelParticleOcclusion.sideClearanceBounds(List.of(new AABB(55, 64, 102, 62, 71, 115)), 0.25D, 0.001D).getFirst();
        require(!bounds.intersects(new AABB(54, 63, 101, 63, 64, 116)), "Approach padding protruded into supporting grass");
        require(bounds.minX == 54.75D && bounds.maxZ == 115.25D, "Lateral approach clearance was lost");
        require(ScmDockingNavigation.alignAtEntry(new Vec3(55, 80, 107.5D), new Vec3(55, 65.5D, 107.5D), 13),
                "A large hull was left unaligned until ground-level arrival");
    }

    private static void slowBypassProgress(){
        var remaining = List.of(new Vec3(34, 0, 0), new Vec3(34, 0, 20));
        var progress = new ManeuverProgress(0, ManeuverProgress.remaining(Vec3.ZERO, remaining));
        for(int tick = 1; tick <= 600; tick++){
            Vec3 position = tick <= 340 ? new Vec3(tick * 0.1D, 0, 0) : new Vec3(34, 0, Math.min(20, (tick - 340) * 0.1D));
            if(tick > 340) remaining = List.of(new Vec3(34, 0, 20));
            progress = progress.advance(tick, ManeuverProgress.remaining(position, remaining));
            require(!progress.stalled(tick, 200), "A moving 2 b/s ship lost its route after ten seconds");
        }
        require(progress.stalled(1000, 200), "A genuinely stalled manoeuvre never expired");
    }

    private static void percentages(){
        require(!ScmCommandRouting.allowsCollisionAvoidance("ship_dock", true, false), "Avoidance took control of connector capture");
        require(!ScmCommandRouting.allowsCollisionAvoidance("ship_dock", false, false), "Explicitly disabled capture checks were re-enabled");
        require(ScmCommandRouting.allowsCollisionAvoidance("ship_navigate", true, false), "Connector capture policy disabled approach-lane avoidance");
        require(!ScmCommandRouting.allowsCollisionAvoidance("ship_navigate", true, true), "Autonomous avoidance overrode manual control");
        double full = ScmNavigationSpeed.requestedSpeed(1, 1000, .25D, .35D, 4, ScmSpeedLimit.UNLIMITED);
        require(full > 28, "Unrestricted percentage navigation retained the old 28 b/s ceiling");
        require(ScmNavigationSpeed.requestedSpeed(0, 1000, .25D, .35D, 4, ScmSpeedLimit.UNLIMITED) == 0,
                "Zero percent requested movement");
        require(ScmNavigationSpeed.requestedSpeed(.5D, 1000, .25D, .35D, 4, new ScmSpeedLimit(40)) == 20,
                "The configured physical speed ceiling was not the percentage reference");
    }

    private static void terrainDoesNotBecomeTraffic() throws Exception{
        UUID id = UUID.randomUUID();
        var start = new Vec3(0, 66, 0);
        var destination = new Vec3(100, 66, 0);
        var participant = new RouteTrafficPriority.Participant(id, start, Vec3.ZERO, List.of(start, destination),
                SablePathfinder.RouteMode.FLIGHT, 4, 6, 28, HULL);
        var vehicle = new TrafficCoordinator.Vehicle(participant, true, false, true);
        var telemetry = new FleetSnapshot.Telemetry(start, Vec3.ZERO, new Vec3(1, 0, 0), Vec3.ZERO,
                destination, new FleetSnapshot.Fuel(1, Double.POSITIVE_INFINITY, true), Set.of(id));
        var snapshot = new FleetSnapshot(0, List.of(vehicle), Map.of(id, telemetry), List.of(),
                Map.of(id, survey((x, z) -> 63)));
        var coordinator = new TrafficCoordinator();
        var method = TrafficCoordinator.class.getDeclaredMethod("planSnapshot", FleetSnapshot.class, RouteTrafficPriority.Settings.class,
                Map.class, boolean.class);
        method.setAccessible(true);
        Object frame = method.invoke(coordinator, snapshot, RouteTrafficPriority.Settings.DEFAULT, Map.of(), false);
        var directives = frame.getClass().getDeclaredMethod("directives");
        directives.setAccessible(true);
        var result = (Map<?, ?>)directives.invoke(frame);
        require(((TrafficCoordinator.Directive)result.get(id)).action() == TrafficCoordinator.Action.FOLLOW,
                "A single ship near terrain was assigned a slow traffic-clearing manoeuvre");
        coordinator.close();
    }

    private static void bypassMustRejoin(){
        UUID id = UUID.randomUUID();
        var start = new Vec3(0, 90, 0);
        var destination = new Vec3(100, 90, 0);
        var participant = new RouteTrafficPriority.Participant(id, start, Vec3.ZERO, List.of(start, destination),
                SablePathfinder.RouteMode.FLIGHT, 4, 6, 28, HULL);
        var vehicle = new TrafficCoordinator.Vehicle(participant, true, false, true);
        var telemetry = new FleetSnapshot.Telemetry(start, Vec3.ZERO, new Vec3(1, 0, 0), Vec3.ZERO,
                destination, new FleetSnapshot.Fuel(1, Double.POSITIVE_INFINITY, true), Set.of(id));
        var points = SurveyNavigation.bypass(survey((x, z) -> 63), vehicle, telemetry, List.of(vehicle));
        require(!points.isEmpty() && points.getLast().equals(new Vec3(32, 90, 0)), "Traffic detour had no rejoin on the requested route");
        points = SurveyNavigation.bypass(survey((x, z) -> x >= 29 && x <= 35 ? 120 : 63), vehicle, telemetry, List.of(vehicle));
        require(points.isEmpty(), "A detour climbed to temporary clear air without a reachable rejoin");
    }

    private static void require(boolean condition, String message){ if(!condition) throw new AssertionError(message); }
}
