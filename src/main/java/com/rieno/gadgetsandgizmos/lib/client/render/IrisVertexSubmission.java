package com.rieno.gadgetsandgizmos.lib.client.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import com.rieno.gadgetsandgizmos.lib.mixin.IrisBatchMetadataAccess;
import net.caffeinemc.mods.sodium.api.vertex.buffer.VertexBufferWriter;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.util.Arrays;

// Keep Iris's ordinary quad normals, tangents and terrain metadata when bypassing its per-vertex hooks.
final class IrisVertexSubmission{
    private static final Hooks HOOKS = resolve();
    private static final ThreadLocal<Vector3f> NORMAL = ThreadLocal.withInitial(Vector3f::new);
    private IrisVertexSubmission(){}

    static boolean supports(VertexConsumer consumer, VertexFormat format){
        return HOOKS != null && format.getOffset(VertexFormatElement.POSITION) == 0
                && format.getOffset(VertexFormatElement.COLOR) == 12 && format.getOffset(VertexFormatElement.UV0) == 16
                && (format != HOOKS.terrain || consumer instanceof IrisBatchMetadataAccess);
    }

    static void push(VertexConsumer consumer, MemoryStack stack, long source, int count, VertexFormat format){
        long output = stack.nmalloc(count * format.getVertexSize());
        copyBase(source, output, count, format, HOOKS);
        extend(consumer, source, output, count, format, HOOKS);
        ((VertexBufferWriter)consumer).sodium$push(stack, output, count, format);
    }

    static void copyBase(long source, long output, int count, VertexFormat format, Hooks hooks){
        int light = format.getOffset(VertexFormatElement.UV2);
        int overlay = format.contains(VertexFormatElement.UV1) ? format.getOffset(VertexFormatElement.UV1) : -1;
        try{
            int entity = (int)hooks.entityId.invokeExact(), block = (int)hooks.blockId.invokeExact(), item = (int)hooks.itemId.invokeExact();
            for(int idx = 0; idx < count; idx++){
                long src = source + idx * 36L, dst = output + idx * (long)format.getVertexSize();
                MemoryUtil.memCopy(src, dst, 24);
                MemoryUtil.memPutInt(dst + light, MemoryUtil.memGetInt(src + 28));
                if(overlay >= 0) MemoryUtil.memPutInt(dst + overlay, MemoryUtil.memGetInt(src + 24));
                if(format != hooks.terrain){
                    int at = format.getOffset(hooks.entityIds);
                    MemoryUtil.memPutShort(dst + at, (short)entity);
                    MemoryUtil.memPutShort(dst + at + 2, (short)block);
                    MemoryUtil.memPutShort(dst + at + 4, (short)item);
                }
            }
        }catch(Throwable error){ throw new IllegalStateException("Cannot preserve Iris entity attributes", error); }
    }

    static void extend(VertexConsumer consumer, long source, long output, int count, VertexFormat format, Hooks hooks){
        int stride = format.getVertexSize();
        int normalOffset = format.getOffset(VertexFormatElement.NORMAL);
        int midUv = format.getOffset(hooks.midUv), tangentOffset = format.getOffset(hooks.tangent);
        var normal = NORMAL.get();
        try{
            boolean recalculate = (boolean)hooks.renderingLevel.invokeExact();
            for(int quad = 0; quad < count; quad += 4){
                long first = source + (long)quad * 36;
                long second = first + 36, third = second + 36, fourth = third + 36;
                hooks.faceNormal.invokeExact(normal,
                        f(first),f(first+4),f(first+8),f(second),f(second+4),f(second+8),
                        f(third),f(third+4),f(third+8),f(fourth),f(fourth+4),f(fourth+8));
                int tangent = (int)hooks.tangentValue.invokeExact(normal.x,normal.y,normal.z,
                        f(first),f(first+4),f(first+8),f(first+16),f(first+20),
                        f(second),f(second+4),f(second+8),f(second+16),f(second+20),
                        f(third),f(third+4),f(third+8),f(third+16),f(third+20));
                int packedNormal = (int)hooks.packNormal.invokeExact(normal.x,normal.y,normal.z,0F);
                float u = (f(first+16)+f(second+16)+f(third+16)+f(fourth+16))*.25F;
                float v = (f(first+20)+f(second+20)+f(third+20)+f(fourth+20))*.25F;
                for(int corner = 0; corner < 4; corner++){
                    long src = first + corner * 36L, dst = output + (quad + corner) * (long)stride;
                    MemoryUtil.memPutInt(dst + normalOffset, recalculate ? packedNormal : MemoryUtil.memGetInt(src + 32));
                    MemoryUtil.memPutInt(dst + tangentOffset, tangent);
                    MemoryUtil.memPutFloat(dst + midUv, u); MemoryUtil.memPutFloat(dst + midUv + 4, v);
                    if(format == hooks.terrain){
                        var metadata = (IrisBatchMetadataAccess)consumer;
                        MemoryUtil.memPutShort(dst + hooks.terrain.getOffset(hooks.entity), (short)metadata.gadgetsngizmos$block());
                        MemoryUtil.memPutShort(dst + hooks.terrain.getOffset(hooks.entity) + 2, (short)metadata.gadgetsngizmos$renderType());
                        int middle = (int)hooks.midBlock.invokeExact(f(src),f(src+4),f(src+8),
                                metadata.gadgetsngizmos$localX(),metadata.gadgetsngizmos$localY(),metadata.gadgetsngizmos$localZ());
                        MemoryUtil.memPutInt(dst + hooks.terrain.getOffset(hooks.middle), middle | 0xFF000000);
                    }
                }
            }
        }catch(Throwable error){ throw new IllegalStateException("Cannot preserve Iris quad attributes", error); }
    }

    private static float f(long address){ return MemoryUtil.memGetFloat(address); }

    private static Hooks resolve(){
        try{
            Class<?> formats = Class.forName("net.irisshaders.iris.vertices.IrisVertexFormats");
            Class<?> helper = Class.forName("net.irisshaders.iris.vertices.NormalHelper");
            var lookup = MethodHandles.publicLookup();
            Class<?> captured = Class.forName("net.irisshaders.iris.uniforms.CapturedRenderingState");
            Object state = captured.getField("INSTANCE").get(null);
            Class<?>[] face = new Class<?>[13]; Arrays.fill(face,float.class); face[0] = Vector3f.class;
            Class<?>[] tangent = new Class<?>[18]; Arrays.fill(tangent,float.class);
            return new Hooks((VertexFormat)formats.getField("TERRAIN").get(null),
                    (VertexFormatElement)formats.getField("MID_TEXTURE_ELEMENT").get(null),
                    (VertexFormatElement)formats.getField("TANGENT_ELEMENT").get(null),
                    (VertexFormatElement)formats.getField("ENTITY_ELEMENT").get(null),
                    (VertexFormatElement)formats.getField("MID_BLOCK_ELEMENT").get(null),
                    (VertexFormatElement)formats.getField("ENTITY_ID_ELEMENT").get(null),
                    lookup.unreflect(helper.getMethod("computeFaceNormalManual",face)),
                    lookup.unreflect(helper.getMethod("computeTangent",tangent)),
                    packNormal(lookup),
                    lookup.unreflect(Class.forName("net.irisshaders.iris.vertices.ExtendedDataHelper").getMethod("computeMidBlock",float.class,float.class,float.class,int.class,int.class,int.class)),
                    lookup.unreflectGetter(Class.forName("net.irisshaders.iris.vertices.ImmediateState").getField("isRenderingLevel")),
                    lookup.unreflect(captured.getMethod("getCurrentRenderedEntity")).bindTo(state),
                    lookup.unreflect(captured.getMethod("getCurrentRenderedBlockEntity")).bindTo(state),
                    lookup.unreflect(captured.getMethod("getCurrentRenderedItem")).bindTo(state));
        }catch(ReflectiveOperationException | LinkageError ignored){ return null; }
    }

    private static MethodHandle packNormal(MethodHandles.Lookup lookup) throws ReflectiveOperationException{
        var normals = Class.forName("net.caffeinemc.mods.sodium.api.util.NormI8");
        try{ return lookup.unreflect(normals.getMethod("pack",float.class,float.class,float.class,float.class)); }
        catch(NoSuchMethodException ignored){
            return MethodHandles.dropArguments(lookup.unreflect(normals.getMethod("pack",float.class,float.class,float.class)),3,float.class);
        }
    }

    record Hooks(VertexFormat terrain, VertexFormatElement midUv, VertexFormatElement tangent, VertexFormatElement entity,
                 VertexFormatElement middle, VertexFormatElement entityIds, MethodHandle faceNormal, MethodHandle tangentValue,
                 MethodHandle packNormal, MethodHandle midBlock, MethodHandle renderingLevel,
                 MethodHandle entityId, MethodHandle blockId, MethodHandle itemId){}
}
