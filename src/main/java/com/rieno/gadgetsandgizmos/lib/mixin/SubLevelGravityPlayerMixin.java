package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.physics.SubLevelGravityApi;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Resolve equipment and emitted frames before player movement begins
@Mixin(Player.class)
public abstract class SubLevelGravityPlayerMixin{
    @Inject(method = "tick", at = @At("HEAD"))
    private void gadgetsngizmos$updateGravity(CallbackInfo ci){ SubLevelGravityApi.tick((Player) (Object) this); }
}
