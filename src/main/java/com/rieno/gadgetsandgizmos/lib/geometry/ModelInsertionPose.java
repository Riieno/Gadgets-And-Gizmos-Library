package com.rieno.gadgetsandgizmos.lib.geometry;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

// Fit a model into a slot and resolve hits against the part that remains outside it.
public final class ModelInsertionPose{
    private ModelInsertionPose(){}

    public static Matrix4f fit(PlanarSurface slot, AABB model, double fraction){
        return fit(slot, model, fraction, net.minecraft.core.Direction.WEST);
    }

    public static Matrix4f fit(PlanarSurface slot, AABB model, double fraction, net.minecraft.core.Direction leadingEdge){
        if(leadingEdge.getAxis().isVertical()) throw new IllegalArgumentException("Inserted models use their Y axis as up");
        Vec3 normal = slot.normal();
        Vec3 up = slot.topLeft().subtract(slot.bottomLeft()).normalize();
        boolean depthX = leadingEdge.getAxis() == net.minecraft.core.Direction.Axis.X;
        Vec3 depth = normal.scale(-leadingEdge.getAxisDirection().getStep());
        Vec3 x = depthX ? depth : up.cross(depth);
        Vec3 z = depthX ? depth.cross(up) : depth;
        double scale = Math.min(slot.topLeft().distanceTo(slot.bottomLeft()) / model.getYsize(),
                slot.topLeft().distanceTo(slot.topRight()) / (depthX ? model.getZsize() : model.getXsize()));
        if(!Double.isFinite(scale) || scale <= 0) throw new IllegalArgumentException("Slot and inserted model must have positive dimensions");
        Vec3 center = slot.topLeft().add(slot.bottomRight()).scale(.5D)
                .add(normal.scale((.5D - Math.clamp(fraction, 0D, 1D)) * (depthX ? model.getXsize() : model.getZsize()) * scale));
        Vec3 origin = model.getCenter();
        return new Matrix4f().m00((float)x.x).m01((float)x.y).m02((float)x.z)
                .m10((float)up.x).m11((float)up.y).m12((float)up.z)
                .m20((float)z.x).m21((float)z.y).m22((float)z.z)
                .m30((float)center.x).m31((float)center.y).m32((float)center.z)
                .scale((float)scale).translate((float)-origin.x, (float)-origin.y, (float)-origin.z);
    }

    // Both endpoints use the slot's authored coordinate frame; stop the ray at the actual block hit.
    public static boolean hitsExposed(PlanarSurface slot, AABB model, double fraction,
            net.minecraft.core.Direction leadingEdge, Vec3 start, Vec3 end){
        double visible = 1D - Math.clamp(fraction, 0D, 1D);
        if(visible <= 0 || end.subtract(start).dot(slot.normal()) >= 0) return false;
        boolean x = leadingEdge.getAxis() == net.minecraft.core.Direction.Axis.X;
        boolean positive = leadingEdge.getAxisDirection().getStep() > 0;
        double size = (x ? model.getXsize() : model.getZsize()) * visible;
        AABB exposed = x ? new AABB(positive ? model.minX : model.maxX - size, model.minY, model.minZ,
                positive ? model.minX + size : model.maxX, model.maxY, model.maxZ)
                : new AABB(model.minX, model.minY, positive ? model.minZ : model.maxZ - size,
                model.maxX, model.maxY, positive ? model.minZ + size : model.maxZ);
        Matrix4f inverse = fit(slot, model, fraction, leadingEdge).invert();
        Vec3 from = transform(inverse, start);
        Vec3 to = transform(inverse, end);
        return exposed.inflate(1E-6D).contains(from) || exposed.inflate(1E-6D).clip(from, to).isPresent();
    }

    private static Vec3 transform(Matrix4f pose, Vec3 point){
        var result = pose.transformPosition(new org.joml.Vector3f((float)point.x, (float)point.y, (float)point.z));
        return new Vec3(result.x, result.y, result.z);
    }
}
