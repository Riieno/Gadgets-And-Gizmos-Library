package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialHistory;
import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialRuntime;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.rieno.guidedtutorials.client.TutorialHistory", remap = false)
public abstract class LegacyTutorialHistoryMixin{
    @Inject(method = "ready", at = @At("HEAD"), cancellable = true, require = 0)
    private static void ready(CallbackInfoReturnable<Boolean> ci){ if(!TutorialRuntime.active(TutorialRuntime.STANDALONE)) ci.setReturnValue(TutorialHistory.ready()); }
    @Inject(method = "autoStart()Z", at = @At("HEAD"), cancellable = true)
    private static void autoStart(CallbackInfoReturnable<Boolean> ci){ if(!TutorialRuntime.active(TutorialRuntime.STANDALONE)) ci.setReturnValue(TutorialHistory.autoStart()); }
    @Inject(method = "autoStart(Z)V", at = @At("HEAD"), cancellable = true)
    private static void autoStart(boolean value, CallbackInfo ci){ if(!TutorialRuntime.active(TutorialRuntime.STANDALONE)){ TutorialHistory.autoStart(value); ci.cancel(); } }
    @Inject(method = "seen", at = @At("HEAD"), cancellable = true)
    private static void seen(ResourceLocation id, int revision, CallbackInfoReturnable<Boolean> ci){ if(!TutorialRuntime.active(TutorialRuntime.STANDALONE)) ci.setReturnValue(TutorialHistory.seen(id, revision)); }
    @Inject(method = "state", at = @At("HEAD"), cancellable = true)
    private static void state(ResourceLocation id, CallbackInfoReturnable<String> ci){ if(!TutorialRuntime.active(TutorialRuntime.STANDALONE)) ci.setReturnValue(TutorialHistory.state(id)); }
    @Inject(method = "complete", at = @At("HEAD"), cancellable = true)
    private static void complete(ResourceLocation id, int revision, CallbackInfo ci){ if(!TutorialRuntime.active(TutorialRuntime.STANDALONE)){ TutorialHistory.complete(id, revision); ci.cancel(); } }
    @Inject(method = "skip", at = @At("HEAD"), cancellable = true)
    private static void skip(ResourceLocation id, int revision, CallbackInfo ci){ if(!TutorialRuntime.active(TutorialRuntime.STANDALONE)){ TutorialHistory.skip(id, revision); ci.cancel(); } }
    @Inject(method = "forget", at = @At("HEAD"), cancellable = true)
    private static void forget(ResourceLocation id, CallbackInfo ci){ if(!TutorialRuntime.active(TutorialRuntime.STANDALONE)){ TutorialHistory.forget(id); ci.cancel(); } }
    @Inject(method = "forgetAll", at = @At("HEAD"), cancellable = true)
    private static void forgetAll(CallbackInfo ci){ if(!TutorialRuntime.active(TutorialRuntime.STANDALONE)){ TutorialHistory.forgetAll(); ci.cancel(); } }
}
