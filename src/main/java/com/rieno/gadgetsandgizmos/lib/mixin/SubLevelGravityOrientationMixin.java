package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.physics.SubLevelGravityApi;
import dev.ryanhcode.sable.api.entity.EntitySubLevelUtil;
import net.minecraft.world.entity.Entity;
import org.joml.Quaterniondc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Connect the library's frame to Sable without modifying Sable's reference sources
@Mixin(value = EntitySubLevelUtil.class, remap = false)
public abstract class SubLevelGravityOrientationMixin{
    @Inject(method = "getCustomEntityOrientation", at = @At("HEAD"), cancellable = true)
    private static void gadgetsngizmos$orientation(Entity entity, float partialTicks, CallbackInfoReturnable<Quaterniondc> ci){
        Quaterniondc frame = SubLevelGravityApi.orientation(entity, partialTicks);
        if(frame != null) ci.setReturnValue(frame);
    }

    @Inject(method = "hasCustomEntityOrientation", at = @At("HEAD"), cancellable = true)
    private static void gadgetsngizmos$hasOrientation(Entity entity, CallbackInfoReturnable<Boolean> ci){
        if(SubLevelGravityApi.isActive(entity)) ci.setReturnValue(true);
    }
}
