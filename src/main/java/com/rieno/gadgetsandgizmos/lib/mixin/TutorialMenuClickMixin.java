package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialMenus;
import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialIsolation;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Slot clicks inside a tutorial sandbox move items in its instanced menu instead of the player's open menu
@Mixin(MultiPlayerGameMode.class)
public abstract class TutorialMenuClickMixin{
    @Inject(method = "handleInventoryMouseClick", at = @At("HEAD"), cancellable = true)
    private void tutorialSlotClick(int containerId, int slotId, int button, ClickType type, Player player, CallbackInfo ci){
        if(!TutorialIsolation.active()) return;
        TutorialMenus.click(slotId, button, type, player);
        ci.cancel();
    }
}
