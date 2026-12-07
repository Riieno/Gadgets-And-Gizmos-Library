package com.rieno.gadgetsandgizmos.lib.mixin;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexFormat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

// Limit packed quad submission to compatible formats and complete primitive boundaries.
@Mixin(BufferBuilder.class)
public interface BufferBuilderBatchAccess{
    @Accessor("format") VertexFormat gadgetsngizmos$format();
    @Accessor("mode") VertexFormat.Mode gadgetsngizmos$mode();
    @Accessor("vertices") int gadgetsngizmos$vertices();
}
