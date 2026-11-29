package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.client.render.GuiTextShadows;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Style;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Filter each styled glyph so mixed-color components keep their light text shadows
@Mixin(targets = "net.minecraft.client.gui.Font$StringRenderOutput")
public abstract class GuiTextShadowMixin{
    @Shadow @Final private boolean dropShadow;
    @Shadow @Final private float r;
    @Shadow @Final private float g;
    @Shadow @Final private float b;
    @Shadow @Final private Font this$0;
    @Shadow private float x;

    @Inject(method = "accept", at = @At("HEAD"), cancellable = true)
    private void gadgetsngizmos$darkText(int idx, Style style, int codePoint, CallbackInfoReturnable<Boolean> cir){
        if(!dropShadow || !GuiTextShadows.isActive(Minecraft.getInstance().screen)) return;
        int color = style.getColor() == null
                ? Math.round(r * 1020) << 16 | Math.round(g * 1020) << 8 | Math.round(b * 1020)
                : style.getColor().getValue();
        if(GuiTextShadows.shouldShadow(color)) return;
        GuiFontAccess font = (GuiFontAccess)this$0;
        x += font.gadgetsngizmos$fontSet(style.getFont()).getGlyphInfo(codePoint, font.gadgetsngizmos$filterGlyphs())
                .getAdvance(style.isBold());
        cir.setReturnValue(true);
    }
}
