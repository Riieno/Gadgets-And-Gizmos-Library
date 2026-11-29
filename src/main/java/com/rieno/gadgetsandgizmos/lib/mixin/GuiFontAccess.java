package com.rieno.gadgetsandgizmos.lib.mixin;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

// Keep skipped shadow glyphs aligned with the font's exact advance and filtering
@Mixin(Font.class)
public interface GuiFontAccess{
    @Invoker("getFontSet") FontSet gadgetsngizmos$fontSet(ResourceLocation id);
    @Accessor("filterFishyGlyphs") boolean gadgetsngizmos$filterGlyphs();
}
