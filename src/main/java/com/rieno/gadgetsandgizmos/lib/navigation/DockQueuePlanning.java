package com.rieno.gadgetsandgizmos.lib.navigation;

import net.minecraft.world.phys.Vec3;
import java.util.List;

// Space waiting hulls behind an entrance without moving them across the active lane
public final class DockQueuePlanning{
    private DockQueuePlanning(){}
    public static Vec3 behindEntrance(List<Vec3> controls, int position, double radius, double spacing, double bottomClearance){
        if(controls == null || controls.size() < 2) throw new IllegalArgumentException("A queue entrance needs a directed route");
        Vec3 entry = controls.getFirst();
        Vec3 tangent = entry.subtract(controls.get(1));
        Vec3 outward = new Vec3(tangent.x, 0, tangent.z).normalize();
        if(outward.lengthSqr() < 1E-8) outward = new Vec3(0, 0, 1);
        double separation = Math.max(8, Math.max(radius * 2 + 4, spacing));
        return entry.add(outward.scale(Math.max(0, radius) + 2 + separation * Math.max(1, position)))
                .add(0, Math.max(0, bottomClearance), 0);
    }
}
