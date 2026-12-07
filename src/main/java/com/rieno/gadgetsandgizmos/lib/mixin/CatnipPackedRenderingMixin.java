package com.rieno.gadgetsandgizmos.lib.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.rieno.gadgetsandgizmos.lib.client.render.PackedVertexBatch;
import net.createmod.catnip.render.ShadeSeparatingSuperByteBuffer;
import org.spongepowered.asm.mixin.Mixin;

// Keep Catnip's transformations, shade, UV animation and lighting while batching its final vertices.
@Mixin(value = ShadeSeparatingSuperByteBuffer.class, remap = false)
public abstract class CatnipPackedRenderingMixin{
    @WrapMethod(method = "renderInto")
    private void gadgetsngizmos$batch(PoseStack poses, VertexConsumer consumer, Operation<Void> original){
        try(var batch = PackedVertexBatch.acquire(consumer)){
            original.call(poses, batch == null ? consumer : batch);
        }
    }
}
