package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.client.view.ViewShaderCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Keep shader availability stable while a camera temporarily uses an unshaded pipeline
@Pseudo
@Mixin(targets = "net.irisshaders.iris.apiimpl.IrisApiV0Impl", remap = false)
public abstract class ViewSceneIrisApiMixin{
    @Inject(method = "isShaderPackInUse", at = @At("RETURN"), cancellable = true, require = 0, remap = false)
    private void retainPlayerShaderPack(CallbackInfoReturnable<Boolean> cir){
        cir.setReturnValue(ViewShaderCompat.shaderPackInUse(cir.getReturnValue()));
    }
}
