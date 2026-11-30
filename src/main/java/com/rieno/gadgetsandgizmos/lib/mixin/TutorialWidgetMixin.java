package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialRenderTargets;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractWidget.class)
public abstract class TutorialWidgetMixin{
    @Inject(method = "render", at = @At("HEAD"))
    private void tutorialWidget(GuiGraphics graphics, int mouseX, int mouseY, float delta, CallbackInfo ci){
        TutorialRenderTargets.widget(graphics, (AbstractWidget)(Object)this);
    }
}
