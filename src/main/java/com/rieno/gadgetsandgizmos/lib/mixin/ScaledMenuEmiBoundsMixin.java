package com.rieno.gadgetsandgizmos.lib.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.rieno.gadgetsandgizmos.lib.client.ui.ScaledMenuScreen;
import dev.emi.emi.api.widget.Bounds;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

// Give EMI the painted viewport of scaled menus instead of their canvas-space container fields
@Pseudo
@Mixin(targets = "dev.emi.emi.screen.EmiScreenBase", remap = false)
public abstract class ScaledMenuEmiBoundsMixin{
    // Place EMI's panels around the scaled canvas so they no longer cover the menu
    @ModifyExpressionValue(method = "of", at = @At(value = "NEW", target = "(IIII)Ldev/emi/emi/api/widget/Bounds;"),
            require = 0, remap = false)
    private static Bounds gadgetsngizmos$scaledMenuBounds(Bounds bounds, @Local(argsOnly = true) Screen screen){
        if(!(screen instanceof ScaledMenuScreen<?> scaled)) return bounds;
        return new Bounds(scaled.getGuiLeft(), scaled.getGuiTop(), scaled.getXSize(), scaled.getYSize());
    }
}
