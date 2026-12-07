package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialRuntime;
import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialRuntimeBridge;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.rieno.guidedtutorials.client.TutorialLaunchers", remap = false)
public abstract class LegacyTutorialLauncherMixin{
    @Inject(method = "register", at = @At("TAIL"))
    private static void launcher(ResourceLocation id, @Coerce Object launcher, CallbackInfo ci){
        if(!TutorialRuntime.active(TutorialRuntime.STANDALONE)) TutorialRuntimeBridge.forwardLauncher(id, launcher, TutorialRuntime.STANDALONE);
    }
}
