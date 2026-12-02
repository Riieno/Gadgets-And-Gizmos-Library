package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.physics.SubLevelGravityApi;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

// Server players accumulate fall distance from validated movement packets
@Mixin(ServerPlayer.class)
public abstract class SubLevelGravityServerPlayerMixin{
    @ModifyArg(method = "doCheckFallDamage", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;checkFallDamage(DZLnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)V"), index = 0)
    private double gadgetsngizmos$fallDistance(double y, @com.llamalad7.mixinextras.sugar.Local(argsOnly = true, ordinal = 0) double x,
            @com.llamalad7.mixinextras.sugar.Local(argsOnly = true, ordinal = 2) double z){
        return SubLevelGravityApi.toLocal((ServerPlayer) (Object) this, new Vec3(x, y, z)).y;
    }
}
