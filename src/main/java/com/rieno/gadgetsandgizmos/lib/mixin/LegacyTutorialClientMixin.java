package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.client.tutorial.GuidedTutorials;
import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialRuntime;
import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialRuntimeBridge;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.function.Function;

@Pseudo
@Mixin(targets = "com.rieno.guidedtutorials.client.GuidedTutorials", remap = false)
public abstract class LegacyTutorialClientMixin{
    @Inject(method = "bootstrap", at = @At("HEAD"), cancellable = true)
    private static void bootstrap(IEventBus bus, CallbackInfo ci){ if(!TutorialRuntime.active(TutorialRuntime.STANDALONE)) ci.cancel(); }
    @Inject(method = "register", at = @At("TAIL"))
    private static void adapter(ResourceLocation id, Function<?, ?> adapter, CallbackInfo ci){
        if(!TutorialRuntime.active(TutorialRuntime.STANDALONE)) TutorialRuntimeBridge.forwardAdapter(id, adapter, TutorialRuntime.STANDALONE);
    }
    @Inject(method = "replay", at = @At("HEAD"), cancellable = true)
    private static void replay(Screen screen, CallbackInfoReturnable<Boolean> ci){
        if(!TutorialRuntime.active(TutorialRuntime.STANDALONE)) ci.setReturnValue(GuidedTutorials.replay(screen));
    }
    @Inject(method = "launch", at = @At("HEAD"), cancellable = true)
    private static void launch(Screen screen, ResourceLocation id, CallbackInfoReturnable<Boolean> ci){
        if(!TutorialRuntime.active(TutorialRuntime.STANDALONE)) ci.setReturnValue(GuidedTutorials.launch(screen, id));
    }
    @Inject(method = "start(Lnet/minecraft/client/gui/screens/Screen;Lnet/minecraft/resources/ResourceLocation;)Z", at = @At("HEAD"), cancellable = true)
    private static void start(Screen screen, ResourceLocation id, CallbackInfoReturnable<Boolean> ci){
        if(!TutorialRuntime.active(TutorialRuntime.STANDALONE)) ci.setReturnValue(GuidedTutorials.start(screen, id));
    }
}
