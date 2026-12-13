package com.rieno.gadgetsandgizmos.lib.geometry;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// Test Minecraft's endpoint containment and entering faces without allocating a clip result
public final class BoxSegmentIntersection{
    private static final double EPSILON = 1.0E-7D;

    private BoxSegmentIntersection(){}

    public static boolean intersects(AABB bounds, Vec3 start, Vec3 end){
        return intersects(bounds.minX, bounds.minY, bounds.minZ, bounds.maxX, bounds.maxY, bounds.maxZ, start, end);
    }

    // Scalar bounds also support expanded hulls without constructing a temporary box
    public static boolean intersects(double minX, double minY, double minZ, double maxX, double maxY, double maxZ,
            Vec3 start, Vec3 end){
        if(contains(minX, minY, minZ, maxX, maxY, maxZ, start)
                || contains(minX, minY, minZ, maxX, maxY, maxZ, end)) return true;
        double dx = end.x - start.x, dy = end.y - start.y, dz = end.z - start.z;
        if(Math.abs(dx) > EPSILON && crosses((dx > 0 ? minX : maxX) - start.x, dx,
                start.y, dy, minY, maxY, start.z, dz, minZ, maxZ)) return true;
        if(Math.abs(dy) > EPSILON && crosses((dy > 0 ? minY : maxY) - start.y, dy,
                start.z, dz, minZ, maxZ, start.x, dx, minX, maxX)) return true;
        return Math.abs(dz) > EPSILON && crosses((dz > 0 ? minZ : maxZ) - start.z, dz,
                start.x, dx, minX, maxX, start.y, dy, minY, maxY);
    }

    private static boolean contains(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, Vec3 point){
        return point.x >= minX && point.x < maxX && point.y >= minY && point.y < maxY && point.z >= minZ && point.z < maxZ;
    }

    private static boolean crosses(double distance, double delta, double first, double firstDelta, double firstMin,
            double firstMax, double second, double secondDelta, double secondMin, double secondMax){
        double fraction = distance / delta;
        if(!(fraction > 0 && fraction < 1)) return false;
        double a = first + fraction * firstDelta, b = second + fraction * secondDelta;
        return firstMin - EPSILON < a && a < firstMax + EPSILON && secondMin - EPSILON < b && b < secondMax + EPSILON;
    }
}
