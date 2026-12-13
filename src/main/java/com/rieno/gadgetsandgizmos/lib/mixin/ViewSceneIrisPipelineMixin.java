package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.client.view.ViewSceneRenderer;
import com.rieno.gadgetsandgizmos.lib.client.view.ViewShaderCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Isolate Iris shader processing to the main view while retaining the loaded pack
@Pseudo
@Mixin(targets = "net.irisshaders.iris.pipeline.PipelineManager", remap = false)
public abstract class ViewSceneIrisPipelineMixin{
    @Inject(method = "<init>", at = @At("RETURN"), require = 1, remap = false)
    private void retainOriginalVanillaPipeline(CallbackInfo ci){
        ViewShaderCompat.retainVanillaPipeline(this);
    }
    // Avoid constructing a second shader pack pipeline for a display source
    @Inject(method = "preparePipeline", at = @At("HEAD"),
            cancellable = true, require = 0, remap = false)
    private void prepareCapturePipeline(CallbackInfoReturnable<Object> cir){
        if(ViewSceneRenderer.isCapturing()) cir.setReturnValue(ViewShaderCompat.capturePipeline(this));
    }
}
