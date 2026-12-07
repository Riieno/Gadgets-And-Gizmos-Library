package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.client.view.ViewSceneRenderer;
import com.rieno.gadgetsandgizmos.lib.client.render.SceneRenderTargets;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Keep the primary screen's glow targets and opaque-depth history out of secondary scene passes
@Pseudo
@Mixin(targets = "net.multyfora.sta.cherenkov.CherenkovRenderer", remap = false)
public abstract class ViewScenePostEffectsMixin{
    @Inject(method = "onRenderStage", at = @At("HEAD"), cancellable = true, require = 0)
    private static void primaryScreenEffects(CallbackInfo ci){
        if(ViewSceneRenderer.isCapturing()) ci.cancel();
    }

    // Allocation unbinds framebuffers; retain the caller before the effect reads its return target
    @WrapOperation(method = "onRenderStage", at = @At(value = "INVOKE",
            target = "Lnet/multyfora/sta/cherenkov/CherenkovRenderer;ensureResources(IILnet/multyfora/sta/cherenkov/CherenkovRenderer$Tier;)V"),
            require = 0)
    private static void preserveAllocationTarget(int width, int height, @Coerce Object tier, Operation<Void> original){
        Runnable restore = SceneRenderTargets.saveBindings();
        try{
            original.call(width, height, tier);
        }finally{
            restore.run();
        }
    }
}
