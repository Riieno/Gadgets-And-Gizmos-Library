package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialKeys;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// GUI shortcut handlers also query the static helpers while captured input is being replayed.
@Mixin(Screen.class)
public abstract class TutorialKeyModifiersMixin{
    @Inject(method = "hasControlDown", at = @At("HEAD"), cancellable = true)
    private static void tutorialControl(CallbackInfoReturnable<Boolean> callback){
        Integer flags = TutorialKeys.modifierOverride();
        if(flags != null) callback.setReturnValue((flags & (Minecraft.ON_OSX ? 8 : 2)) != 0);
    }
    @Inject(method = "hasShiftDown", at = @At("HEAD"), cancellable = true)
    private static void tutorialShift(CallbackInfoReturnable<Boolean> callback){
        Integer flags = TutorialKeys.modifierOverride();
        if(flags != null) callback.setReturnValue((flags & 1) != 0);
    }
    @Inject(method = "hasAltDown", at = @At("HEAD"), cancellable = true)
    private static void tutorialAlt(CallbackInfoReturnable<Boolean> callback){
        Integer flags = TutorialKeys.modifierOverride();
        if(flags != null) callback.setReturnValue((flags & 4) != 0);
    }
}
