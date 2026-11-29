package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialMenus;
import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialIsolation;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;

// Closing a sandbox screen must not run its instanced menu's removal, which could release shared block state such as chest lids.
// A condition wrapper rather than a redirect, so another tutorial runtime can wrap the same call.
@Mixin(AbstractContainerScreen.class)
public abstract class TutorialMenuRemovalMixin{
    @WrapWithCondition(method = "removed", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/inventory/AbstractContainerMenu;removed(Lnet/minecraft/world/entity/player/Player;)V"))
    private boolean tutorialMenuRemoval(AbstractContainerMenu menu, Player player){
        return !(TutorialIsolation.active() && TutorialMenus.instanced(menu));
    }
}
