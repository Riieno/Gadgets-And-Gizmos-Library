package com.rieno.gadgetsandgizmos.lib.navigation;

import com.rieno.gadgetsandgizmos.lib.create.schedule.ScheduleDestinationPackets;
import com.rieno.gadgetsandgizmos.lib.create.schedule.ScheduleDestinationProvider.Destination;
import com.rieno.gadgetsandgizmos.lib.scm.ScmSpeedControl;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// Verify flight checkpoint capture and custom schedule destination transport
public final class NavigationDestinationChecks{
    private static int checks;

    public static void main(String[] args){
        checkCompoundHullRoute();
        Vec3 bypass = new Vec3(8, 74, -5), destination = new Vec3(120, 68, 90);
        check(WaypointCapture.intermediate(List.of(bypass), 0, destination), "A local bypass endpoint is not an arrival");
        check(!WaypointCapture.intermediate(List.of(destination), 0, destination), "The real destination keeps its arrival policy");
        check(WaypointCapture.intermediate(List.of(bypass, destination), 0, destination), "Flight bends require ordered capture");
        for(double arrival : new double[]{0.01D, 0.25D, 0.75D, 4D}){
            double radius = 0.0625D;
            double tolerance = WaypointCapture.controlTolerance(arrival, radius);
            check(tolerance <= arrival && tolerance < radius, "Feedback must stop inside the waypoint radius");
            check(ScmSpeedControl.captureApproachSpeed(radius * 1.01D, tolerance, 0.35D, 2.5D, 0.25D) > 0,
                    "A ship outside waypoint capture must retain approach propulsion");
        }
        check(SablePathfinder.advanceWaypointProgress(List.of(bypass), 0, bypass.add(-2, 0, 0),
                bypass.add(2, 0, 0), 0.0625D).nextWaypointIndex() == 1, "Crossed checkpoints are captured between ticks");
        check(SablePathfinder.advanceWaypointProgress(List.of(bypass), 0, Vec3.ZERO,
                new Vec3(1, 0, 0), 0.0625D).nextWaypointIndex() == 0, "A large hull's leading edge cannot consume distant flight checkpoints");

        List<Destination> names = new ArrayList<>();
        names.add(new Destination("Harbour West", 80));
        names.add(new Destination("Harbour West", 10));
        names.add(new Destination("Harbour East", 30));
        names.add(new Destination("", 0));
        names.add(new Destination("x".repeat(ScheduleDestinationPackets.MAX_NAME_LENGTH + 1), 0));
        var normalized = ScheduleDestinationPackets.normalize(names);
        check(normalized.equals(List.of(new Destination("Harbour West", 10), new Destination("Harbour East", 30))),
                "Duplicate berth names retain their nearest distance and invalid names are omitted");
        for(int idx = 0; idx < 600; idx++) names.add(new Destination("Dock " + idx, idx));
        check(ScheduleDestinationPackets.normalize(names).size() == ScheduleDestinationPackets.MAX_DESTINATIONS,
                "Destination synchronization stays bounded");
        UUID token = UUID.randomUUID();
        var response = new ScheduleDestinationPackets.Response(7, token, normalized);
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try{
            ScheduleDestinationPackets.Response.STREAM_CODEC.encode(buffer, response);
            check(ScheduleDestinationPackets.Response.STREAM_CODEC.decode(buffer).equals(response),
                    "The menu, screen token, names and distances survive synchronization");
        }finally{ buffer.release(); }
        System.out.println("Navigation and schedule destination checks passed: " + checks + " assertions");
    }

    private static void checkCompoundHullRoute(){
        Vec3 start = new Vec3(0, 64, 0), destination = new Vec3(60, 64, 0);
        var hull = List.of(new AABB(-6, -3, -5, 6, 3, 5), new AABB(-4, -2, 8, 4, 2, 13));
        var obstacles = List.of(new DockTrafficGeometry.Obstacle(UUID.randomUUID(),
                List.of(new AABB(18, 58, -3, 22, 70, 18))));
        SablePathfinder.Validator validator = query -> DockTrafficGeometry.blocker(
                List.of(query.start(), query.end()), hull, obstacles) == null
                ? SablePathfinder.Traversal.clear(query.mode()) : SablePathfinder.Traversal.blocked();
        var request = new SablePathfinder.Request(null, SablePathfinder.Location.world(start),
                SablePathfinder.Location.world(destination), new SablePathfinder.Safety(15, 6, 3),
                SablePathfinder.Movement.FLIGHT, 2, 100, 8192, 0.25D, validator);
        var plan = SablePathfinder.queue(request);
        plan.advance(1);
        check(!plan.result().reachedDestination(), "A search frontier is not a completed large-ship route");
        for(int tick = 0; !plan.finished() && tick < 2048; tick++) plan.advance(32);
        check(plan.finished() && plan.result().reachedDestination(), "A large hull and connected body find a complete route around a wall");
        Vec3 cursor = start;
        for(var waypoint : plan.result().waypoints()){
            check(DockTrafficGeometry.blocker(List.of(cursor, waypoint.position()), hull, obstacles) == null,
                    "Every accepted leg clears both connected hull pieces");
            cursor = waypoint.position();
        }
        check(cursor.distanceToSqr(destination) < 1.0E-8D, "A completed route ends at the requested destination");
    }

    private static void check(boolean value, String message){
        if(!value) throw new AssertionError(message);
        checks++;
    }
}
