package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialRenderTargets;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Observe GUI drawing only while a tutorial sandbox is being painted.
@Mixin(GuiGraphics.class)
public abstract class TutorialGraphicsMixin{
    @Inject(method = "fill(Lnet/minecraft/client/renderer/RenderType;IIIIII)V", at = @At("HEAD"))
    private void tutorialFill(RenderType type, int x1, int y1, int x2, int y2, int z, int color, CallbackInfo ci){
        if((color >>> 24) != 0) TutorialRenderTargets.painted((GuiGraphics)(Object)this, "fill", Math.min(x1, x2), Math.min(y1, y2), Math.abs(x2 - x1), Math.abs(y2 - y1));
    }
    @Inject(method = "fillGradient(Lnet/minecraft/client/renderer/RenderType;IIIIIII)V", at = @At("HEAD"))
    private void tutorialGradient(RenderType type, int x1, int y1, int x2, int y2, int color1, int color2, int z, CallbackInfo ci){
        if((color1 >>> 24) != 0 || (color2 >>> 24) != 0) TutorialRenderTargets.painted((GuiGraphics)(Object)this, "gradient", Math.min(x1, x2), Math.min(y1, y2), Math.abs(x2 - x1), Math.abs(y2 - y1));
    }
    @Inject(method = "drawString(Lnet/minecraft/client/gui/Font;Ljava/lang/String;FFIZ)I", at = @At("HEAD"), remap = false)
    private void tutorialText(Font font, String text, float x, float y, int color, boolean shadow, CallbackInfoReturnable<Integer> cir){
        if(TutorialRenderTargets.active() && text != null) TutorialRenderTargets.painted((GuiGraphics)(Object)this, "text", x, y, font.width(text), font.lineHeight);
    }
    @Inject(method = "drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;FFIZ)I", at = @At("HEAD"), remap = false)
    private void tutorialFormattedText(Font font, FormattedCharSequence text, float x, float y, int color, boolean shadow, CallbackInfoReturnable<Integer> cir){
        if(TutorialRenderTargets.active()) TutorialRenderTargets.painted((GuiGraphics)(Object)this, "text", x, y, font.width(text), font.lineHeight);
    }
    @Inject(method = "innerBlit(Lnet/minecraft/resources/ResourceLocation;IIIIIFFFF)V", at = @At("HEAD"))
    private void tutorialTexture(ResourceLocation texture, int x1, int x2, int y1, int y2, int z, float u1, float u2, float v1, float v2, CallbackInfo ci){
        TutorialRenderTargets.painted((GuiGraphics)(Object)this, "texture", x1, y1, x2 - x1, y2 - y1);
    }
    @Inject(method = "innerBlit(Lnet/minecraft/resources/ResourceLocation;IIIIIFFFFFFFF)V", at = @At("HEAD"))
    private void tutorialTintedTexture(ResourceLocation texture, int x1, int x2, int y1, int y2, int z, float u1, float u2, float v1, float v2,
                                       float r, float g, float b, float a, CallbackInfo ci){
        if(a > 0) TutorialRenderTargets.painted((GuiGraphics)(Object)this, "texture", x1, y1, x2 - x1, y2 - y1);
    }
    @Inject(method = "renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;IIII)V", at = @At("HEAD"))
    private void tutorialItem(LivingEntity entity, Level level, ItemStack stack, int x, int y, int seed, int offset, CallbackInfo ci){
        if(!stack.isEmpty()) TutorialRenderTargets.painted((GuiGraphics)(Object)this, "item", x, y, 16, 16);
    }
    @Inject(method = "applyScissor", at = @At("HEAD"))
    private void tutorialScissor(ScreenRectangle rect, CallbackInfo ci){ TutorialRenderTargets.scissor((GuiGraphics)(Object)this, rect); }
}
