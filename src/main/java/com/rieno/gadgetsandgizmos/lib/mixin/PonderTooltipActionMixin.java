package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.client.ponder.PonderTooltipActions;
import com.mojang.blaze3d.systems.RenderSystem;
import net.createmod.catnip.animation.LerpedFloat;
import net.createmod.ponder.api.registration.SceneRegistryAccess;
import net.createmod.ponder.enums.PonderKeybinds;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Preserve Ponder's key binding, hold timing, progress bar and tooltip colours for custom destinations
@Pseudo
@Mixin(targets = "net.createmod.ponder.foundation.PonderTooltipHandler", remap = false, priority = 2000)
public abstract class PonderTooltipActionMixin{
    @Shadow static LerpedFloat holdKeyProgress;
    @Shadow static ItemStack hoveredStack;
    @Shadow static ItemStack trackingStack;
    @Shadow static boolean subject;
    @Shadow static boolean deferTick;

    @Redirect(method = "updateHovered", at = @At(value = "INVOKE",
            target = "Lnet/createmod/ponder/api/registration/SceneRegistryAccess;doScenesExistForId(Lnet/minecraft/resources/ResourceLocation;)Z"))
    private static boolean customDestination(SceneRegistryAccess scenes, ResourceLocation id, ItemStack stack){
        return PonderTooltipActions.registered(stack)
                ? PonderTooltipActions.available(stack, Minecraft.getInstance().screen) : scenes.doScenesExistForId(id);
    }

    // Claim completed custom holds before another integration can compile a scene
    @Inject(method = "deferredTick", at = @At("HEAD"), cancellable = true)
    private static void openCustomDestinationEarly(CallbackInfo ci){
        if(hoveredStack.isEmpty() || subject || holdKeyProgress.getValue() < 1
                || !RenderSystem.isOnRenderThread() || !PonderKeybinds.PONDER.isDown()) return;
        openCustomDestination(ci);
    }

    @Inject(method = "deferredTick", at = @At(value = "INVOKE",
            target = "Lnet/createmod/ponder/foundation/ui/PonderUI;of(Lnet/minecraft/world/item/ItemStack;)Lnet/createmod/ponder/foundation/ui/PonderUI;"), cancellable = true)
    private static void openCustomDestination(CallbackInfo ci){
        if(!PonderTooltipActions.registered(trackingStack)) return;
        if(Minecraft.getInstance().screen == null) return;
        deferTick = false;
        PonderTooltipActions.open(trackingStack, Minecraft.getInstance().screen);
        holdKeyProgress.startWithValue(0);
        hoveredStack = ItemStack.EMPTY;
        trackingStack = ItemStack.EMPTY;
        ci.cancel();
    }
}
