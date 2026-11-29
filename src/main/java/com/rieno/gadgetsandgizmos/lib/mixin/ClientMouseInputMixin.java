package com.rieno.gadgetsandgizmos.lib.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.rieno.gadgetsandgizmos.lib.client.input.ClientInputHandlers;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Offer mouse movement, buttons and wheel input to registered gameplay controllers
@Mixin(MouseHandler.class)
public abstract class ClientMouseInputMixin{
    @Inject(method = "turnPlayer", cancellable = true,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
    private void gg$move(double partialTicks, CallbackInfo ci, @Local(ordinal = 4) double yaw,
                         @Local(ordinal = 5) double pitch, @Local(ordinal = 0) int invertY){
        var player = Minecraft.getInstance().player;
        if(player != null && !player.isSpectator() && ClientInputHandlers.move(yaw, pitch * invertY)) ci.cancel();
    }
    @Inject(method = "onPress", at = @At("HEAD"), cancellable = true)
    private void gg$button(long window, int button, int action, int modifiers, CallbackInfo ci){
        if(window == Minecraft.getInstance().getWindow().getWindow() && ClientInputHandlers.button(button, action)) ci.cancel();
    }
    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void gg$scroll(long window, double horizontal, double vertical, CallbackInfo ci){
        if(window == Minecraft.getInstance().getWindow().getWindow() && ClientInputHandlers.scroll(horizontal, vertical)) ci.cancel();
    }
}
