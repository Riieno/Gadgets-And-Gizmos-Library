package com.rieno.gadgetsandgizmos.lib.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.rieno.gadgetsandgizmos.lib.physics.SubLevelGravityApi;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PowderSnowBlock;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Keep vanilla travel's gravity, drag, levitation and fluid calculations in the player's frame
@Mixin(LivingEntity.class)
public abstract class SubLevelGravityTravelMixin extends Entity{
    @Shadow protected boolean jumping;
    @Shadow public abstract boolean onClimbable();
    @Shadow private Vec3 handleOnClimbable(Vec3 movement){ throw new AssertionError(); }
    @Shadow private float getFrictionInfluencedSpeed(float friction){ throw new AssertionError(); }
    @Shadow protected abstract float getJumpPower();

    protected SubLevelGravityTravelMixin(EntityType<?> type, Level level){ super(type, level); }

    @WrapMethod(method = "jumpFromGround")
    private void gadgetsngizmos$jumpAlongGravity(Operation<Void> original){
        if(!SubLevelGravityApi.isActive(this)){
            original.call();
            return;
        }
        float power = getJumpPower();
        if(power <= 1.0E-5F) return;
        Vec3 up = SubLevelGravityApi.down(this).scale(-1);
        Vec3 velocity = getDeltaMovement();
        setDeltaMovement(velocity.add(up.scale(power - velocity.dot(up))));
        if(isSprinting()) addDeltaMovement(SubLevelGravityApi.movementInput(new Vec3(0, 0, 1), 0.2F, getYRot(), up));
        hasImpulse = true;
    }

    @WrapOperation(method = "travel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;getDeltaMovement()Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 gadgetsngizmos$localVelocity(LivingEntity entity, Operation<Vec3> original){
        return SubLevelGravityApi.toLocal(entity, original.call(entity));
    }

    @WrapOperation(method = "travel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V"))
    private void gadgetsngizmos$worldVelocity(LivingEntity entity, Vec3 velocity, Operation<Void> original){
        original.call(entity, SubLevelGravityApi.toWorld(entity, velocity));
    }

    @WrapOperation(method = "travel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;setDeltaMovement(DDD)V"))
    private void gadgetsngizmos$worldComponents(LivingEntity entity, double x, double y, double z, Operation<Void> original){
        Vec3 velocity = SubLevelGravityApi.toWorld(entity, new Vec3(x, y, z));
        original.call(entity, velocity.x, velocity.y, velocity.z);
    }

    @WrapOperation(method = "travel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V"))
    private void gadgetsngizmos$worldMovement(LivingEntity entity, MoverType type, Vec3 movement, Operation<Void> original){
        original.call(entity, type, SubLevelGravityApi.toWorld(entity, movement));
    }

    @WrapOperation(method = "travel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;handleRelativeFrictionAndCalculateMovement(Lnet/minecraft/world/phys/Vec3;F)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 gadgetsngizmos$localTravel(LivingEntity entity, Vec3 input, float friction, Operation<Vec3> original){
        return SubLevelGravityApi.toLocal(entity, original.call(entity, input, friction));
    }

    @WrapOperation(method = "travel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;getLookAngle()Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 gadgetsngizmos$localLook(LivingEntity entity, Operation<Vec3> original){
        return SubLevelGravityApi.toLocal(entity, original.call(entity));
    }

    // Movement stays world-space while Sable resolves collisions; climbing uses the local vertical axis
    @Inject(method = "handleRelativeFrictionAndCalculateMovement", at = @At("HEAD"), cancellable = true)
    private void gadgetsngizmos$orientedMovement(Vec3 input, float friction, CallbackInfoReturnable<Vec3> ci){
        if(!SubLevelGravityApi.isActive(this)) return;
        moveRelative(getFrictionInfluencedSpeed(friction), input);
        Vec3 velocity = handleOnClimbable(SubLevelGravityApi.toLocal(this, getDeltaMovement()));
        setDeltaMovement(SubLevelGravityApi.toWorld(this, velocity));
        move(MoverType.SELF, getDeltaMovement());
        velocity = SubLevelGravityApi.toLocal(this, getDeltaMovement());
        if((horizontalCollision || jumping) && (onClimbable()
                || getInBlockState().is(Blocks.POWDER_SNOW) && PowderSnowBlock.canEntityWalkOnPowderSnow(this))){
            velocity = new Vec3(velocity.x, 0.2, velocity.z);
        }
        ci.setReturnValue(SubLevelGravityApi.toWorld(this, velocity));
    }
}
