package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialIsolation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.rieno.guidedtutorials.tutorial.TutorialIsolation", remap = false)
public abstract class LegacyTutorialIsolationMixin{
    @Inject(method = "active", at = @At("HEAD"), cancellable = true)
    private static void sharedScope(CallbackInfoReturnable<Boolean> ci){ if(TutorialIsolation.localActive()) ci.setReturnValue(true); }
}
