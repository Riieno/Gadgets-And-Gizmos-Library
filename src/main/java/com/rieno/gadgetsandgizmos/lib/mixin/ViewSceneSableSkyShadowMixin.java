package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.client.view.ViewSceneRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// A camera's completion must not rebuild the shared player shadow map through a nested Veil render
@Pseudo
@Mixin(targets = "dev.ryanhcode.sable.render.sky_light_shadow.SableSkyLightShadows", remap = false)
public abstract class ViewSceneSableSkyShadowMixin{
    @Inject(method = "renderShadowMap", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void retainPlayerShadows(CallbackInfo ci){
        if(ViewSceneRenderer.isCapturing()) ci.cancel();
    }
}
