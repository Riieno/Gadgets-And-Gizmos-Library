package com.rieno.gadgetsandgizmos.lib.client.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import org.lwjgl.system.MemoryUtil;

// Replay vertices packed in a vanilla vertex format through a consumer's ordinary attribute calls
public final class PackedVertexReplay{
    private PackedVertexReplay(){}

    public static void replay(VertexConsumer target, long ptr, int count, VertexFormat format){
        if(target == null || count <= 0 || !format.contains(VertexFormatElement.POSITION)) return;
        int stride = format.getVertexSize();
        int position = format.getOffset(VertexFormatElement.POSITION);
        int color = offset(format, VertexFormatElement.COLOR);
        int uv = offset(format, VertexFormatElement.UV0);
        int overlay = offset(format, VertexFormatElement.UV1);
        int light = offset(format, VertexFormatElement.UV2);
        int normal = offset(format, VertexFormatElement.NORMAL);
        for(int idx = 0; idx < count; idx++){
            long base = ptr + (long)idx * stride;
            target.addVertex(MemoryUtil.memGetFloat(base + position), MemoryUtil.memGetFloat(base + position + 4),
                    MemoryUtil.memGetFloat(base + position + 8));
            if(color >= 0){
                // Vanilla packs colour as red, green, blue, alpha bytes
                int rgba = MemoryUtil.memGetInt(base + color);
                target.setColor(rgba & 0xFF, rgba >>> 8 & 0xFF, rgba >>> 16 & 0xFF, rgba >>> 24);
            }
            if(uv >= 0) target.setUv(MemoryUtil.memGetFloat(base + uv), MemoryUtil.memGetFloat(base + uv + 4));
            if(overlay >= 0) target.setUv1(MemoryUtil.memGetShort(base + overlay), MemoryUtil.memGetShort(base + overlay + 2));
            if(light >= 0) target.setUv2(MemoryUtil.memGetShort(base + light), MemoryUtil.memGetShort(base + light + 2));
            if(normal >= 0) target.setNormal(MemoryUtil.memGetByte(base + normal) / 127F,
                    MemoryUtil.memGetByte(base + normal + 1) / 127F, MemoryUtil.memGetByte(base + normal + 2) / 127F);
        }
    }

    private static int offset(VertexFormat format, VertexFormatElement element){
        return format.contains(element) ? format.getOffset(element) : -1;
    }
}
