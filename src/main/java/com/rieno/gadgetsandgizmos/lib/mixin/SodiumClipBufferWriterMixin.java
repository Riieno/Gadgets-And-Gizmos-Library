package com.rieno.gadgetsandgizmos.lib.mixin;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.rieno.gadgetsandgizmos.lib.client.render.PackedVertexReplay;
import net.caffeinemc.mods.sodium.api.vertex.buffer.VertexBufferWriter;
import org.lwjgl.system.MemoryStack;
import org.spongepowered.asm.mixin.Mixin;

// Accept Sodium's packed vertex writes into the planar clip buffer, applied only while Sodium is loaded
@Mixin(targets = "com.rieno.gadgetsandgizmos.lib.client.render.PlanarQuadClipBuffer$Consumer", remap = false)
public abstract class SodiumClipBufferWriterMixin implements VertexBufferWriter{
    @Override public void sodium$push(MemoryStack stack, long ptr, int count, VertexFormat format){
        PackedVertexReplay.replay((VertexConsumer)(Object)this, ptr, count, format);
    }
}
