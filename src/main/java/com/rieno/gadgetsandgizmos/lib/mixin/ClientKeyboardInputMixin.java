package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.client.input.ClientActionKey;
import com.rieno.gadgetsandgizmos.lib.client.input.ClientInputHandlers;
import net.minecraft.client.KeyboardHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Offer raw keyboard events to registered gameplay controllers
@Mixin(KeyboardHandler.class)
public abstract class ClientKeyboardInputMixin{
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void gg$keyboard(long window, int key, int scanCode, int action, int modifiers, CallbackInfo ci){
        if(ClientActionKey.canHandleGameplayInput(window) && ClientInputHandlers.key(key, scanCode, action)) ci.cancel();
    }
}
