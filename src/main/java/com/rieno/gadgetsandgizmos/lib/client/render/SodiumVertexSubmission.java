package com.rieno.gadgetsandgizmos.lib.client.render;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.rieno.gadgetsandgizmos.lib.mixin.BufferBuilderBatchAccess;
import net.caffeinemc.mods.sodium.api.vertex.buffer.VertexBufferWriter;
import org.lwjgl.system.MemoryStack;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

// Keep Sodium's optional API outside the normal consumer's class loading path.
final class SodiumVertexSubmission{
    private static final WriterHooks WRITER = writerHooks();
    private static final VertexFormat IRIS_ENTITY = irisFormat("ENTITY");
    private static final VertexFormat IRIS_TERRAIN = irisFormat("TERRAIN");
    private SodiumVertexSubmission(){}

    static boolean supports(VertexConsumer consumer){
        if(!(consumer instanceof BufferBuilderBatchAccess buffer) || buffer.gadgetsngizmos$mode() != VertexFormat.Mode.QUADS
                || (buffer.gadgetsngizmos$vertices() & 3) != 0) return false;
        VertexFormat format = buffer.gadgetsngizmos$format();
        return (format == DefaultVertexFormat.NEW_ENTITY || format == DefaultVertexFormat.BLOCK
                || ((format == IRIS_ENTITY || format == IRIS_TERRAIN) && IrisVertexSubmission.supports(consumer, format)))
                && consumer instanceof VertexBufferWriter && canUseIntrinsics(consumer);
    }

    static void push(VertexConsumer consumer, long address, int count){
        try(var stack = MemoryStack.stackPush()){
            VertexFormat format = ((BufferBuilderBatchAccess)consumer).gadgetsngizmos$format();
            if(format == IRIS_ENTITY || format == IRIS_TERRAIN){
                IrisVertexSubmission.push(consumer, stack, address, count, format);
                return;
            }
            // Use Sodium's conversion for vanilla entity and block formats.
            push(consumer, stack, address, count, DefaultVertexFormat.NEW_ENTITY);
        }
    }

    // Resolve the naming scheme once; neither vertex submission nor its support probe uses reflective lookup.
    private static WriterHooks writerHooks(){
        try{
            return new WriterHooks(writerMethod("sodium$canUseIntrinsics", "canUseIntrinsics", MethodType.methodType(boolean.class)),
                    writerMethod("sodium$push", "push", MethodType.methodType(void.class,
                            MemoryStack.class, long.class, int.class, VertexFormat.class)));
        }catch(ReflectiveOperationException | LinkageError ignored){ return null; }
    }

    private static MethodHandle writerMethod(String current, String legacy, MethodType type) throws ReflectiveOperationException{
        var lookup = MethodHandles.publicLookup();
        try{ return lookup.findVirtual(VertexBufferWriter.class, current, type); }
        catch(NoSuchMethodException ignored){ return lookup.findVirtual(VertexBufferWriter.class, legacy, type); }
    }

    private static boolean canUseIntrinsics(VertexConsumer consumer){
        if(WRITER == null) return false;
        try{ return (boolean)WRITER.supports.invokeExact((VertexBufferWriter)consumer); }
        catch(Throwable error){ throw new IllegalStateException("Cannot query Sodium vertex writer support", error); }
    }

    // Iris and vanilla formats share the same version-compatible writer call.
    static void push(VertexConsumer consumer, MemoryStack stack, long address, int count, VertexFormat format){
        if(WRITER == null) throw new IllegalStateException("Sodium vertex writer API is unavailable");
        try{ WRITER.push.invokeExact((VertexBufferWriter)consumer, stack, address, count, format); }
        catch(Throwable error){ throw new IllegalStateException("Cannot submit Sodium packed vertices", error); }
    }

    private record WriterHooks(MethodHandle supports, MethodHandle push){}

    static VertexFormat irisFormat(String name){
        if(!com.rieno.gadgetsandgizmos.lib.compat.MixinCompatibility.isModLoaded("iris")) return null;
        try{
            return (VertexFormat)Class.forName("net.irisshaders.iris.vertices.IrisVertexFormats").getField(name).get(null);
        }catch(ReflectiveOperationException | LinkageError ignored){ return null; }
    }
}
