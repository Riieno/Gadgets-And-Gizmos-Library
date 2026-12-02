package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.physics.SubLevelGravityApi;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Keep interaction rays and eye queries aligned with the physical player above their feet
@Mixin(Entity.class)
public abstract class SubLevelGravityEyeMixin{
    // Sable applies its look-vector hook on the client; use the same gravity frame on the server
    @Inject(method = "calculateViewVector", at = @At("RETURN"), cancellable = true)
    private void gadgetsngizmos$serverLook(float pitch, float yaw, CallbackInfoReturnable<Vec3> ci){
        Entity entity = (Entity) (Object) this;
        if(!entity.level().isClientSide) ci.setReturnValue(SubLevelGravityApi.toWorld(entity, ci.getReturnValue()));
    }

    @Inject(method = "getEyePosition()Lnet/minecraft/world/phys/Vec3;", at = @At("HEAD"), cancellable = true)
    private void gadgetsngizmos$eyes(CallbackInfoReturnable<Vec3> ci){
        Entity entity = (Entity) (Object) this;
        var tilt = SubLevelGravityApi.orientation(entity, 1);
        if(tilt != null) ci.setReturnValue(SubLevelGravityApi.eyePosition(entity.position(), tilt, entity.getEyeHeight()));
    }

    @Inject(method = "getEyePosition(F)Lnet/minecraft/world/phys/Vec3;", at = @At("HEAD"), cancellable = true)
    private void gadgetsngizmos$interpolatedEyes(float partialTicks, CallbackInfoReturnable<Vec3> ci){
        Entity entity = (Entity) (Object) this;
        var tilt = SubLevelGravityApi.orientation(entity, partialTicks);
        if(tilt != null){
            Vec3 feet = new Vec3(entity.xo, entity.yo, entity.zo).lerp(entity.position(), partialTicks);
            ci.setReturnValue(SubLevelGravityApi.eyePosition(feet, tilt, entity.getEyeHeight()));
        }
    }
}
