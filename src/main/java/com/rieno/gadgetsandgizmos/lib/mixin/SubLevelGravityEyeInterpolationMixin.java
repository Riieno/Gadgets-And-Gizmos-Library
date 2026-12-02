package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.physics.SubLevelGravityApi;
import dev.ryanhcode.sable.ActiveSableCompanion;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Function;

// Reuse rendered ship poses for camera, lighting and picking without changing player position
@Mixin(value = ActiveSableCompanion.class, remap = false)
public abstract class SubLevelGravityEyeInterpolationMixin{
    @Inject(method = "getEyePositionInterpolated", at = @At("HEAD"), cancellable = true)
    private void gadgetsngizmos$renderEyes(Entity entity, float partialTicks, CallbackInfoReturnable<Vec3> ci){
        Function<SubLevel, Pose3dc> poses = body -> body instanceof ClientSubLevel client
                ? client.renderPose(partialTicks) : body.logicalPose();
        var tilt = SubLevelGravityApi.orientation(entity, partialTicks, poses);
        if(tilt != null){
            Vec3 feet = SubLevelGravityApi.interpolatedFeetPosition(entity, partialTicks, poses);
            ci.setReturnValue(SubLevelGravityApi.eyePosition(feet, tilt, entity.getEyeHeight()));
        }
    }
}
