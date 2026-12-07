package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.client.ponder.PonderTooltipActions;
import net.createmod.catnip.animation.LerpedFloat;
import net.createmod.ponder.api.registration.SceneRegistryAccess;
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
@Mixin(targets = "net.createmod.ponder.foundation.PonderTooltipHandler", remap = false)
public abstract class PonderTooltipActionMixin{
    @Shadow static LerpedFloat holdKeyProgress;
    @Shadow static ItemStack hoveredStack;
    @Shadow static ItemStack trackingStack;

    @Redirect(method = "updateHovered", at = @At(value = "INVOKE",
            target = "Lnet/createmod/ponder/api/registration/SceneRegistryAccess;doScenesExistForId(Lnet/minecraft/resources/ResourceLocation;)Z"))
    private static boolean customDestination(SceneRegistryAccess scenes, ResourceLocation id, ItemStack stack){
        return PonderTooltipActions.registered(stack)
                ? PonderTooltipActions.available(stack, Minecraft.getInstance().screen) : scenes.doScenesExistForId(id);
    }

    @Inject(method = "deferredTick", at = @At(value = "INVOKE",
            target = "Lnet/createmod/ponder/foundation/ui/PonderUI;of(Lnet/minecraft/world/item/ItemStack;)Lnet/createmod/ponder/foundation/ui/PonderUI;"), cancellable = true)
    private static void openCustomDestination(CallbackInfo ci){
        if(!PonderTooltipActions.registered(trackingStack)) return;
        PonderTooltipActions.open(trackingStack, Minecraft.getInstance().screen);
        holdKeyProgress.startWithValue(0);
        hoveredStack = ItemStack.EMPTY;
        trackingStack = ItemStack.EMPTY;
        ci.cancel();
    }
}
