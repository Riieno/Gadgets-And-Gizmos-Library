package com.rieno.gadgetsandgizmos.lib.geometry;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

// Map authored block geometry into a cardinal mounting frame, including offsets along its normal.
public record ModelMountPose(Direction normal, Direction forward, double offset){
    public ModelMountPose{
        if(normal == null || forward == null || normal.getAxis() == forward.getAxis() || !Double.isFinite(offset))
            throw new IllegalArgumentException("Mount directions must be perpendicular and the offset finite");
    }

    public Vec3 toBlock(Vec3 point){
        Vec3 y = Vec3.atLowerCornerOf(normal.getNormal());
        Vec3 z = Vec3.atLowerCornerOf(forward.getNormal());
        return new Vec3(.5D, .5D, .5D).add(y.scale(offset))
                .add(y.cross(z).scale(point.x - .5D)).add(y.scale(point.y - .5D)).add(z.scale(point.z - .5D));
    }

    public Vec3 toModel(Vec3 point){
        Vec3 y = Vec3.atLowerCornerOf(normal.getNormal());
        Vec3 z = Vec3.atLowerCornerOf(forward.getNormal());
        Vec3 local = point.subtract(.5D, .5D, .5D).subtract(y.scale(offset));
        return new Vec3(local.dot(y.cross(z)) + .5D, local.dot(y) + .5D, local.dot(z) + .5D);
    }
}
