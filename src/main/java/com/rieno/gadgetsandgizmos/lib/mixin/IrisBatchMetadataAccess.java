package com.rieno.gadgetsandgizmos.lib.mixin;

import com.mojang.blaze3d.vertex.BufferBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

// Read the current terrain material context supplied by Iris's immediate renderer.
@Mixin(value = BufferBuilder.class, remap = false)
public interface IrisBatchMetadataAccess{
    @Accessor("currentBlock") int gadgetsngizmos$block();
    @Accessor("currentRenderType") byte gadgetsngizmos$renderType();
    @Accessor("currentLocalPosX") int gadgetsngizmos$localX();
    @Accessor("currentLocalPosY") int gadgetsngizmos$localY();
    @Accessor("currentLocalPosZ") int gadgetsngizmos$localZ();
}
