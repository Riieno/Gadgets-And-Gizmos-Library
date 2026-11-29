package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.client.view.ViewSceneRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Leave worker batches queued while a secondary scene captures the world
@Pseudo
@Mixin(targets = "me.cortex.voxy.client.core.rendering.hierachical.AsyncNodeManager", remap = false)
public abstract class ViewSceneVoxyNodeManagerMixin{
    @Inject(method = "tick(Lme/cortex/voxy/client/core/gl/GlBuffer;Lme/cortex/voxy/client/core/rendering/hierachical/NodeCleaner;)Z",
            at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void retainWorldUpdates(CallbackInfoReturnable<Boolean> cir){
        if(ViewSceneRenderer.isCapturing()) cir.setReturnValue(false);
    }

    // Current Voxy builds return nothing from the node tick
    @Inject(method = "tick(Lme/cortex/voxy/client/core/gl/GlBuffer;Lme/cortex/voxy/client/core/rendering/hierachical/NodeCleaner;)V",
            at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void retainCurrentWorldUpdates(CallbackInfo ci){
        if(ViewSceneRenderer.isCapturing()) ci.cancel();
    }
}
