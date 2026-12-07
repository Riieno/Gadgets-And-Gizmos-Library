package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.client.ui.GuiFonts;
import net.minecraft.client.renderer.texture.AbstractTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

// Retain smooth glyph coverage when Minecraft's text render state binds an opted-in atlas
@Mixin(AbstractTexture.class)
public abstract class GuiFontFilterMixin{
    @ModifyVariable(method = "setFilter(ZZ)V", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private boolean smoothFont(boolean blur){
        return blur || GuiFonts.linearFiltering((AbstractTexture)(Object)this);
    }
}
