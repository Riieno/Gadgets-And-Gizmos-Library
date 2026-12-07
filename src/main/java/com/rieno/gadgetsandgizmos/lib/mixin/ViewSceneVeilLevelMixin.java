package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.client.view.ViewSceneRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// A secondary LevelRenderer joining the same level must not delete world-wide render allocations
@Pseudo
@Mixin(targets = "foundry.veil.api.client.render.VeilRenderSystem", remap = false)
public abstract class ViewSceneVeilLevelMixin{
    @Inject(method = "clearLevel", at = @At("HEAD"), cancellable = true)
    private static void retainPrimaryLevel(CallbackInfo ci){
        if(ViewSceneRenderer.isCapturing()) ci.cancel();
    }

    // Skip primary deferred lighting without selecting Veil's shared perspective terrain collectors
    @Inject(method = "drawLights", at = @At("HEAD"), cancellable = true)
    private static void retainPrimaryLighting(CallbackInfoReturnable<Boolean> cir){
        if(ViewSceneRenderer.isCapturing()) cir.setReturnValue(false);
    }
}
