package com.rieno.gadgetsandgizmos.lib.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.rieno.gadgetsandgizmos.lib.physics.SubLevelCollisionOverrides;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

// Keep the suppression active through chunk uploads and later block edits
@Mixin(targets = "dev.ryanhcode.sable.physics.impl.rapier.RapierPhysicsPipeline", remap = false)
public abstract class BearingCollisionShapeMixin{
    @Shadow @Final private ServerLevel level;
    @WrapOperation(method = "handleChunkSectionAddition", at = @At(value = "INVOKE", target = "Ldev/ryanhcode/sable/physics/impl/rapier/Rapier3D;addChunk(JIII[IZI)V"))
    private void gadgetsngizmos$chunk(long scene, int x, int y, int z, int[] data, boolean global, int id, Operation<Void> original){
        original.call(scene, x, y, z, SubLevelCollisionOverrides.disabled(level, x << 4, z << 4) ? new int[data.length] : data, global, id);
    }
    @WrapOperation(method = "handleBlockChange", at = @At(value = "INVOKE", target = "Ldev/ryanhcode/sable/physics/impl/rapier/Rapier3D;changeBlock(JIIII)V"))
    private void gadgetsngizmos$block(long scene, int x, int y, int z, int state, Operation<Void> original){
        original.call(scene, x, y, z, SubLevelCollisionOverrides.disabled(level, x, z) ? 0 : state);
    }
}
