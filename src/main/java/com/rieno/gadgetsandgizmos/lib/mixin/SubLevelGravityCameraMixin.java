package com.rieno.gadgetsandgizmos.lib.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.rieno.gadgetsandgizmos.lib.physics.SubLevelGravityApi;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Camera;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import net.minecraft.world.entity.Entity;

// Place the camera above the same feet used by collision before third-person offsets are applied
@Mixin(Camera.class)
public abstract class SubLevelGravityCameraMixin{
    @Shadow private float eyeHeightOld;
    @Shadow private float eyeHeight;
    @Shadow protected abstract void setPosition(double x, double y, double z);

    @WrapOperation(method = "setup", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;setPosition(DDD)V"))
    private void gadgetsngizmos$feetAlignedCamera(Camera camera, double x, double y, double z, Operation<Void> original,
            @Local(argsOnly = true) Entity entity, @Local(argsOnly = true) float partialTicks){
        original.call(camera, x, y, z);
        var tilt = SubLevelGravityApi.orientation(entity, partialTicks, body -> body instanceof ClientSubLevel client
                ? client.renderPose(partialTicks) : body.logicalPose());
        if(tilt == null) return;
        var feet = SubLevelGravityApi.interpolatedFeetPosition(entity, partialTicks, body -> body instanceof ClientSubLevel client
                ? client.renderPose(partialTicks) : body.logicalPose());
        var eye = SubLevelGravityApi.eyePosition(feet, tilt, Mth.lerp(partialTicks, eyeHeightOld, eyeHeight));
        setPosition(eye.x, eye.y, eye.z);
    }
}
