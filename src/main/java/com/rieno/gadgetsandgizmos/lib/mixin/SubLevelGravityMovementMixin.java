package com.rieno.gadgetsandgizmos.lib.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.sugar.Local;
import com.rieno.gadgetsandgizmos.lib.physics.SubLevelGravityApi;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Project collision response and fall distance onto local up instead of the world's Y axis
@Mixin(Entity.class)
public abstract class SubLevelGravityMovementMixin{
    @WrapMethod(method = "moveRelative")
    private void gadgetsngizmos$playerHeading(float speed, Vec3 input, Operation<Void> original){
        Entity entity = (Entity) (Object) this;
        if(!SubLevelGravityApi.isActive(entity)){
            original.call(speed, input);
            return;
        }
        Vec3 up = SubLevelGravityApi.down(entity).scale(-1);
        entity.addDeltaMovement(SubLevelGravityApi.movementInput(input, speed, entity.getYRot(), up));
    }

    @Inject(method = "move", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;setOnGroundWithMovement(ZLnet/minecraft/world/phys/Vec3;)V",
            shift = At.Shift.AFTER))
    private void gadgetsngizmos$verticalCollision(MoverType type, Vec3 movement, CallbackInfo ci){
        Entity entity = (Entity) (Object) this;
        if(!entity.verticalCollision || !SubLevelGravityApi.isActive(entity)) return;
        Vec3 velocity = SubLevelGravityApi.toLocal(entity, entity.getDeltaMovement());
        entity.setDeltaMovement(SubLevelGravityApi.toWorld(entity, new Vec3(velocity.x, 0, velocity.z)));
    }

    @WrapOperation(method = "move", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;checkFallDamage(DZLnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)V"))
    private void gadgetsngizmos$fallDistance(Entity entity, double y, boolean grounded, BlockState state, BlockPos pos,
            Operation<Void> original, @Local(ordinal = 1) Vec3 movement){
        original.call(entity, SubLevelGravityApi.isActive(entity) ? SubLevelGravityApi.toLocal(entity, movement).y : y,
                grounded, state, pos);
    }

    @WrapOperation(method = "move", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/Vec3;multiply(DDD)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 gadgetsngizmos$surfaceDrag(Vec3 velocity, double x, double y, double z, Operation<Vec3> original){
        Entity entity = (Entity) (Object) this;
        return SubLevelGravityApi.toWorld(entity, original.call(SubLevelGravityApi.toLocal(entity, velocity), x, y, z));
    }
}
