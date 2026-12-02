package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.physics.SubLevelGravityApi;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.mixinhelpers.camera.camera_rotation.EntitySubLevelRotationHelper;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.world.entity.Entity;
import org.joml.Quaterniond;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Function;

// Keep gravity tilt separate from heading carried by the tracked deck
@Mixin(value = EntitySubLevelRotationHelper.class, remap = false)
public abstract class SubLevelGravityViewMixin{
    @Inject(method = "getEntityOrientation", at = @At("HEAD"), cancellable = true)
    private static void gadgetsngizmos$keepFacing(Entity entity, Function<SubLevel, Pose3dc> poses, float partialTicks,
            EntitySubLevelRotationHelper.Type type, CallbackInfoReturnable<Quaterniond> ci){
        var tilt = SubLevelGravityApi.orientation(entity, partialTicks, poses);
        if(tilt != null){
            Quaterniond inherited = EntitySubLevelRotationHelper.getSubLevelInheritedOrientation(entity, poses, type);
            ci.setReturnValue(inherited != null ? inherited : new Quaterniond(tilt));
        }
    }
}
