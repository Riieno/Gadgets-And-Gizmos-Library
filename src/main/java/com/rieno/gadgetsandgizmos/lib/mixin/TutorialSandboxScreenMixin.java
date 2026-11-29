package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialSandboxScreen;
import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialIsolation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Screens opened or closed by a tutorial sandbox stay inside its screen stack
@Mixin(Minecraft.class)
public abstract class TutorialSandboxScreenMixin{
    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void isolateTutorialScreen(Screen screen, CallbackInfo ci){
        if(TutorialIsolation.active() && TutorialSandboxScreen.redirect(screen)) ci.cancel();
    }
}
