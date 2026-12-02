package com.rieno.gadgetsandgizmos.lib.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.rieno.gadgetsandgizmos.lib.physics.SubLevelGravityApi;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// Boats integrate gravity directly instead of calling Entity.applyGravity
@Mixin(Boat.class)
public abstract class SubLevelGravityBoatMixin{
    @WrapOperation(method = {"floatBoat", "controlBoat"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/vehicle/Boat;getDeltaMovement()Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 gadgetsngizmos$localBoatVelocity(Boat boat, Operation<Vec3> original){
        return SubLevelGravityApi.toLocal(boat, original.call(boat));
    }
    @WrapOperation(method = "floatBoat", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/vehicle/Boat;setDeltaMovement(DDD)V"))
    private void gadgetsngizmos$worldBoatVelocity(Boat boat, double x, double y, double z, Operation<Void> original){
        Vec3 world = SubLevelGravityApi.toWorld(boat, new Vec3(x, y, z));
        original.call(boat, world.x, world.y, world.z);
    }
    @WrapOperation(method = {"floatBoat", "controlBoat"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/vehicle/Boat;setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V"))
    private void gadgetsngizmos$worldBoatMovement(Boat boat, Vec3 motion, Operation<Void> original){
        original.call(boat, SubLevelGravityApi.toWorld(boat, motion));
    }
}
