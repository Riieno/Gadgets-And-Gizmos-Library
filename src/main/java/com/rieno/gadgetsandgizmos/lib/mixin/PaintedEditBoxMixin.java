package com.rieno.gadgetsandgizmos.lib.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.rieno.gadgetsandgizmos.lib.client.ui.PaintedEditBox;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// Keep the bordered field's input metrics while allowing its host to replace the vanilla black sprite
@Mixin(EditBox.class)
public abstract class PaintedEditBoxMixin{
    @WrapWithCondition(method = "renderWidget", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;blitSprite(Lnet/minecraft/resources/ResourceLocation;IIII)V"))
    private boolean defaultBackground(GuiGraphics graphics, ResourceLocation sprite, int x, int y, int width, int height){
        return !((Object)this instanceof PaintedEditBox);
    }
}
