package com.rieno.gadgetsandgizmos.lib.mixin;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.OutlineBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

// Include the outline source's private native allocation in scene disposal
@Mixin(OutlineBufferSource.class)
public interface ViewSceneOutlineBufferAccess{
    @Accessor("outlineBufferSource")
    MultiBufferSource.BufferSource gadgetsngizmos$outlineBufferSource();
}
