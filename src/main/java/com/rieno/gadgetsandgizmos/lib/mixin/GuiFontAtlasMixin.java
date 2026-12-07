package com.rieno.gadgetsandgizmos.lib.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.rieno.gadgetsandgizmos.lib.client.ui.GuiFonts;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

// Associate all newly baked font textures with their family, including atlases recreated on reload
@Mixin(FontSet.class)
public abstract class GuiFontAtlasMixin{
    @Shadow @Final private ResourceLocation name;

    @WrapOperation(method = "stitch", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/texture/TextureManager;register(Lnet/minecraft/resources/ResourceLocation;Lnet/minecraft/client/renderer/texture/AbstractTexture;)V"))
    private void trackFont(TextureManager manager, ResourceLocation id, AbstractTexture texture, Operation<Void> original){
        GuiFonts.trackTexture(name, texture);
        original.call(manager, id, texture);
    }
}
