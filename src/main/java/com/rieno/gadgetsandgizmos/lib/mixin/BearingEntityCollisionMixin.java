package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.physics.SubLevelCollisionOverrides;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.entity_collision.SubLevelEntityCollision;
import dev.ryanhcode.sable.util.LevelAccelerator;
import dev.ryanhcode.sable.api.math.LevelReusedVectors;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Match player and entity collision to the native body mask on both logical sides
@Mixin(value = SubLevelEntityCollision.class, remap = false)
public abstract class BearingEntityCollisionMixin{
    @Inject(method = "getSubLevelEntityCollisionShape", at = @At("HEAD"), cancellable = true)
    private static void gadgetsngizmos$shape(Entity entity, Vector3dc center, Pose3dc pose, BlockState state,
            LevelAccelerator level, BlockPos pos, LevelReusedVectors vectors, CallbackInfoReturnable<VoxelShape> ci){
        if(SubLevelCollisionOverrides.disabled(entity.level(), pos.getX(), pos.getZ())) ci.setReturnValue(Shapes.empty());
    }
}
