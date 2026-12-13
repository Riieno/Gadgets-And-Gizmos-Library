package com.rieno.gadgetsandgizmos.lib.navigation;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

// Separate non-intersecting lane travel while retaining following, merging and crossing conflicts
public final class DockLaneTraffic{
    private DockLaneTraffic(){}

    public static boolean independent(List<Vec3> first, List<AABB> firstHull, List<Vec3> second, List<AABB> secondHull){
        if(first.isEmpty() || second.isEmpty() || firstHull.isEmpty() || secondHull.isEmpty()) return false;
        return !DockTrafficGeometry.routesConflict(DockTrafficGeometry.routePrefix(first, 16), firstHull,
                DockTrafficGeometry.routePrefix(second, 16), secondHull);
    }
}
