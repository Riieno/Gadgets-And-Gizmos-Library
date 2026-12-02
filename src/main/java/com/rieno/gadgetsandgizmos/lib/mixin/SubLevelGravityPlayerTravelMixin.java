package com.rieno.gadgetsandgizmos.lib.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.rieno.gadgetsandgizmos.lib.physics.SubLevelGravityApi;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Preserve the player's swim steering and creative flight along the same local axes
@Mixin(Player.class)
public abstract class SubLevelGravityPlayerTravelMixin{
    // Sneaking must test the deck below the real feet rather than world-down beneath the camera anchor
    @Inject(method = "maybeBackOffFromEdge", at = @At("HEAD"), cancellable = true)
    private void gadgetsngizmos$deckEdge(Vec3 movement, MoverType type, CallbackInfoReturnable<Vec3> ci){
        Player player = (Player) (Object) this;
        if(!SubLevelGravityApi.isActive(player)) return;
        Vec3 local = SubLevelGravityApi.toLocal(player, movement);
        if(player.isShiftKeyDown() && player.onGround() && !player.getAbilities().flying && local.y <= 0
                && (type == MoverType.SELF || type == MoverType.PLAYER)){
            Vec3 feet = SubLevelGravityApi.feetPosition(player);
            for(int idx = 0; idx < 256 && (local.x != 0 || local.z != 0); idx++){
                Vec3 target = feet.add(SubLevelGravityApi.toWorld(player, new Vec3(local.x, 0, local.z)));
                if(SubLevelGravityApi.hasSupport(player, target, player.maxUpStep() + 0.1)) break;
                local = new Vec3(Math.copySign(Math.max(0, Math.abs(local.x) - 0.05), local.x), local.y,
                        Math.copySign(Math.max(0, Math.abs(local.z) - 0.05), local.z));
            }
            movement = SubLevelGravityApi.toWorld(player, local);
        }
        ci.setReturnValue(movement);
    }

    @WrapOperation(method = "travel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;getDeltaMovement()Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 gadgetsngizmos$localVelocity(Player player, Operation<Vec3> original){
        return SubLevelGravityApi.toLocal(player, original.call(player));
    }

    @WrapOperation(method = "travel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;getLookAngle()Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 gadgetsngizmos$localLook(Player player, Operation<Vec3> original){
        return SubLevelGravityApi.toLocal(player, original.call(player));
    }

    @WrapOperation(method = "travel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V"))
    private void gadgetsngizmos$worldVelocity(Player player, Vec3 velocity, Operation<Void> original){
        original.call(player, SubLevelGravityApi.toWorld(player, velocity));
    }

    @WrapOperation(method = "travel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;setDeltaMovement(DDD)V"))
    private void gadgetsngizmos$worldComponents(Player player, double x, double y, double z, Operation<Void> original){
        Vec3 velocity = SubLevelGravityApi.toWorld(player, new Vec3(x, y, z));
        original.call(player, velocity.x, velocity.y, velocity.z);
    }
}
