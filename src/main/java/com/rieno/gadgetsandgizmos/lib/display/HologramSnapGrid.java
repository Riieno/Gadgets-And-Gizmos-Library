package com.rieno.gadgetsandgizmos.lib.display;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

// Share quarter-block positions and angular steps between edit gestures and lattice rendering.
public final class HologramSnapGrid{
    public static final double STEP = .25, ANGLE_STEP = Math.PI / 12;
    private HologramSnapGrid(){}
    public static double coordinate(double value){ return Math.round(value / STEP) * STEP; }
    public static Vec3 snap(Vec3 point){ return new Vec3(coordinate(point.x), coordinate(point.y), coordinate(point.z)); }
    public static double snapAngle(double radians){ return Math.round(radians / ANGLE_STEP) * ANGLE_STEP; }
    public static double snapSize(double value){ return Math.clamp(coordinate(value), STEP, HologramPlane.MAX_SIZE); }
    public static Quaterniond snapRotation(Quaterniondc rotation){
        double angle = 2 * Math.acos(Math.clamp(rotation.w(), -1, 1));
        var axis = new Vector3d(rotation.x(), rotation.y(), rotation.z());
        if(axis.lengthSquared() < 1E-12) return new Quaterniond();
        axis.normalize();
        return new Quaterniond().rotationAxis(snapAngle(angle), axis.x, axis.y, axis.z);
    }
    public static HologramPlane snapPose(HologramPlane plane){
        var angles = plane.orientation().getEulerAnglesYXZ(new Vector3d());
        var rotation = new Quaterniond().rotationYXZ(snapAngle(angles.y), snapAngle(angles.x), snapAngle(angles.z));
        return new HologramPlane(snap(plane.center()), HologramPlane.rotateVector(rotation, new Vec3(1, 0, 0)),
                HologramPlane.rotateVector(rotation, new Vec3(0, 1, 0)), plane.width(), plane.height());
    }
    // Recover an edited canvas onto the owner's absolute angle, size and position grid.
    public static HologramPlane snapCanvas(HologramPlane plane){
        var oriented = snapPose(plane);
        var resized = new HologramPlane(plane.center(), oriented.right(), oriented.up(), snapSize(plane.width()), snapSize(plane.height()));
        return alignHandle(resized, HologramPlane.Handle.TOP_LEFT, resized.corner(HologramPlane.Handle.TOP_LEFT));
    }
    // Put the actual selected handle on a lattice point after quantizing its rectangular geometry.
    public static HologramPlane snapHandle(HologramPlane plane, HologramPlane.Handle handle, Vec3 target){
        return alignHandle(snapCanvas(plane), handle, target);
    }
    private static HologramPlane alignHandle(HologramPlane plane, HologramPlane.Handle handle, Vec3 target){
        return plane.at(plane.center().add(snap(target).subtract(plane.corner(handle))));
    }
    // Keep the snapped center on a lattice point inside the placement radius at the boundary.
    public static HologramPlane constrain(HologramPlane plane, Vec3 origin, double radius, boolean snap){
        return constrain(plane, origin, radius, snap, HologramPlane.Handle.MOVE);
    }
    public static HologramPlane constrain(HologramPlane plane, Vec3 origin, double radius, boolean snap, HologramPlane.Handle anchor){
        var limited = plane.clampCenter(origin, radius);
        if(!snap) return limited;
        var anchorOffset = limited.corner(anchor).subtract(limited.center());
        var rounded = snap(limited.corner(anchor));
        Vec3 best = origin;
        double distance = Double.POSITIVE_INFINITY;
        for(int x = -1; x <= 1; x++) for(int y = -1; y <= 1; y++) for(int z = -1; z <= 1; z++){
            var point = rounded.add(x * STEP, y * STEP, z * STEP).subtract(anchorOffset);
            if(point.distanceToSqr(origin) > radius * radius + 1E-8) continue;
            double next = point.distanceToSqr(plane.center());
            if(next < distance){ best = point; distance = next; }
        }
        return limited.at(best);
    }
}
