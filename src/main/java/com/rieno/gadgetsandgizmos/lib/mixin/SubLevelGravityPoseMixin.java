package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.physics.SableEntityPoseApi;
import com.rieno.gadgetsandgizmos.lib.physics.SubLevelGravityApi;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// A ceiling above world-up is the floor beneath the feet when gravity is inverted
@Mixin(Player.class)
public abstract class SubLevelGravityPoseMixin{
    @Inject(method = "canPlayerFitWithinBlocksAndEntitiesWhen", at = @At("HEAD"), cancellable = true)
    private void gadgetsngizmos$orientedFit(Pose pose, CallbackInfoReturnable<Boolean> ci){
        Player player = (Player) (Object) this;
        var orientation = SubLevelGravityApi.orientation(player, 1);
        if(orientation != null) ci.setReturnValue(SableEntityPoseApi.canFit(player, player.getDimensions(pose), orientation));
    }
}
