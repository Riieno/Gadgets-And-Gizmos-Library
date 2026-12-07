package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.client.view.ViewSceneRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Preserve the player's shared particle-depth snapshot while a secondary level renders
@Pseudo
@Mixin(targets = "com.rekindled.embers.EmbersClientEvents", remap = false)
public abstract class ViewSceneEmbersDepthMixin{
    @Inject(method = "onWorldRender", at = @At("HEAD"), cancellable = true, require = 0)
    private static void primaryParticleDepth(CallbackInfo ci){
        if(ViewSceneRenderer.isCapturing()) ci.cancel();
    }
}
