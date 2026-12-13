package com.rieno.gadgetsandgizmos.lib.client.render;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.rieno.gadgetsandgizmos.lib.mixin.BufferBuilderBatchAccess;
import net.caffeinemc.mods.sodium.api.vertex.buffer.VertexBufferWriter;
import org.lwjgl.system.MemoryStack;

// Keep Sodium's optional API outside the normal consumer's class loading path.
final class SodiumVertexSubmission{
    private static final VertexFormat IRIS_ENTITY = irisFormat("ENTITY");
    private static final VertexFormat IRIS_TERRAIN = irisFormat("TERRAIN");
    private SodiumVertexSubmission(){}

    static boolean supports(VertexConsumer consumer){
        if(!(consumer instanceof BufferBuilderBatchAccess buffer) || buffer.gadgetsngizmos$mode() != VertexFormat.Mode.QUADS
                || (buffer.gadgetsngizmos$vertices() & 3) != 0) return false;
        VertexFormat format = buffer.gadgetsngizmos$format();
        return (format == DefaultVertexFormat.NEW_ENTITY || format == DefaultVertexFormat.BLOCK
                || ((format == IRIS_ENTITY || format == IRIS_TERRAIN) && IrisVertexSubmission.supports(consumer, format)))
                && consumer instanceof VertexBufferWriter writer && writer.sodium$canUseIntrinsics();
    }

    static void push(VertexConsumer consumer, long address, int count){
        try(var stack = MemoryStack.stackPush()){
            VertexFormat format = ((BufferBuilderBatchAccess)consumer).gadgetsngizmos$format();
            if(format == IRIS_ENTITY || format == IRIS_TERRAIN){
                IrisVertexSubmission.push(consumer, stack, address, count, format);
                return;
            }
            // Use Sodium's conversion for vanilla entity and block formats.
            ((VertexBufferWriter)consumer).sodium$push(stack, address, count, DefaultVertexFormat.NEW_ENTITY);
        }
    }

    static VertexFormat irisFormat(String name){
        if(!com.rieno.gadgetsandgizmos.lib.compat.MixinCompatibility.isModLoaded("iris")) return null;
        try{
            return (VertexFormat)Class.forName("net.irisshaders.iris.vertices.IrisVertexFormats").getField(name).get(null);
        }catch(ReflectiveOperationException | LinkageError ignored){ return null; }
    }
}
