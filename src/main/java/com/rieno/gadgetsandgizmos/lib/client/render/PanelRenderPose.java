package com.rieno.gadgetsandgizmos.lib.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

// Orient a surface model on a horizontal block face without allocating a matrix per draw.
public final class PanelRenderPose{
    private static final Matrix4f[] ROTATIONS = rotations();
    private PanelRenderPose(){}

    public static void apply(PoseStack poses, BlockPos origin, Vec3 center, Direction facing, double offset){
        if(facing.getAxis().isVertical()) throw new IllegalArgumentException("Panel facing must be horizontal");
        poses.translate(center.x - origin.getX() + facing.getStepX() * offset, center.y - origin.getY(),
                center.z - origin.getZ() + facing.getStepZ() * offset);
        poses.mulPose(ROTATIONS[facing.ordinal()]);
    }

    private static Matrix4f[] rotations(){
        var rotations = new Matrix4f[Direction.values().length];
        for(var face : Direction.Plane.HORIZONTAL){
            rotations[face.ordinal()] = new Matrix4f().set(
                    face.getStepZ(), 0, -face.getStepX(), 0, face.getStepX(), 0, face.getStepZ(), 0,
                    0, -1, 0, 0, 0, 0, 0, 1);
        }
        return rotations;
    }
}
