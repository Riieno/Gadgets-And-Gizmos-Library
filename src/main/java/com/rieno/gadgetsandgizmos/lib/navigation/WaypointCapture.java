package com.rieno.gadgetsandgizmos.lib.navigation;

import net.minecraft.world.phys.Vec3;

import java.util.List;

// Keep intermediate route capture independent of the final destination's arrival tolerance
public final class WaypointCapture{
    private WaypointCapture(){}

    // A bypass endpoint still needs waypoint capture when it is not the command destination
    public static boolean intermediate(List<Vec3> route, int index, Vec3 destination){
        return route != null && index >= 0 && index < route.size()
                && (index + 1 < route.size() || destination == null
                || route.get(index).distanceToSqr(destination) > 1.0E-8D);
    }

    // Stop inside the capture radius so position feedback cannot park outside the route checkpoint
    public static double controlTolerance(double destinationTolerance, double captureRadius){
        double tolerance = Double.isFinite(destinationTolerance) ? Math.max(0.0D, destinationTolerance) : 0.0D;
        double radius = Double.isFinite(captureRadius) ? Math.max(0.0D, captureRadius) : 0.0D;
        return Math.min(tolerance, radius * 0.5D);
    }
}
