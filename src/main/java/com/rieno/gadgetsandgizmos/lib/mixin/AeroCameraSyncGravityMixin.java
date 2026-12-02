package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.physics.SubLevelGravityApi;
import net.minecraft.client.Minecraft;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Camera Sync's extra tilt and picking transform must yield while gravity already supplies that frame
@Pseudo
@Mixin(targets = "com.playsi.aero_cam_sync.client.CameraUtils", remap = false)
public abstract class AeroCameraSyncGravityMixin{
    @Shadow @Final private static Quaternionf smoothedTilt;

    @Inject(method = "shouldApplyTilt", at = @At("HEAD"), cancellable = true)
    private static void gadgetsngizmos$singleGravityTilt(CallbackInfoReturnable<Boolean> ci){
        if(!SubLevelGravityApi.isActive(Minecraft.getInstance().player)) return;
        smoothedTilt.identity();
        ci.setReturnValue(false);
    }
}
