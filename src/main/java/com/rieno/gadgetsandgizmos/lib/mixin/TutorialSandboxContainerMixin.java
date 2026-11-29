package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialSandboxScreen;
import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialIsolation;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// A sandboxed container screen must not close the player's real open menu
@Mixin(LocalPlayer.class)
public abstract class TutorialSandboxContainerMixin{
    @Inject(method = {"closeContainer", "clientSideCloseContainer"}, at = @At("HEAD"), cancellable = true)
    private void isolateTutorialContainer(CallbackInfo ci){
        if(!TutorialIsolation.active()) return;
        TutorialSandboxScreen.redirect(null);
        ci.cancel();
    }
}
