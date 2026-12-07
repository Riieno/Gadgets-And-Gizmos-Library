package com.rieno.gadgetsandgizmos.lib.client.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.rieno.gadgetsandgizmos.lib.compat.MixinCompatibility;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;

// Batch complete entity quads while preserving consumers that require individual attribute calls.
public final class PackedVertexBatch implements VertexConsumer, AutoCloseable{
    private static final int STRIDE = 36;
    private static final int CAPACITY = 256;
    private static final ThreadLocal<ArrayDeque<PackedVertexBatch>> POOL = ThreadLocal.withInitial(ArrayDeque::new);
    private final ByteBuffer memory = MemoryUtil.memAlloc(STRIDE * CAPACITY);
    private final long address = MemoryUtil.memAddress(memory);
    private VertexConsumer target;
    private int count;
    private long vertex;

    private PackedVertexBatch(){}

    // Return null when a wrapper or renderer cannot accept packed entity vertices.
    public static PackedVertexBatch acquire(VertexConsumer target){
        if(!MixinCompatibility.isModLoaded("sodium") || !SodiumVertexSubmission.supports(target)) return null;
        PackedVertexBatch batch = POOL.get().pollFirst();
        if(batch == null) batch = new PackedVertexBatch();
        batch.target = target;
        batch.count = 0;
        return batch;
    }

    @Override public VertexConsumer addVertex(float x, float y, float z){
        if(count == CAPACITY) flush();
        vertex = address + (long)count++ * STRIDE;
        MemoryUtil.memSet(vertex, 0, STRIDE);
        MemoryUtil.memPutFloat(vertex, x);
        MemoryUtil.memPutFloat(vertex + 4, y);
        MemoryUtil.memPutFloat(vertex + 8, z);
        MemoryUtil.memPutInt(vertex + 12, -1);
        return this;
    }

    @Override public VertexConsumer setColor(int r, int g, int b, int a){
        MemoryUtil.memPutInt(vertex + 12, r & 255 | (g & 255) << 8 | (b & 255) << 16 | (a & 255) << 24);
        return this;
    }
    @Override public VertexConsumer setUv(float u, float v){
        MemoryUtil.memPutFloat(vertex + 16, u); MemoryUtil.memPutFloat(vertex + 20, v); return this;
    }
    @Override public VertexConsumer setUv1(int u, int v){
        MemoryUtil.memPutInt(vertex + 24, u & 65535 | v << 16); return this;
    }
    @Override public VertexConsumer setUv2(int u, int v){
        MemoryUtil.memPutInt(vertex + 28, u & 65535 | v << 16); return this;
    }
    @Override public VertexConsumer setNormal(float x, float y, float z){
        MemoryUtil.memPutByte(vertex + 32, normal(x));
        MemoryUtil.memPutByte(vertex + 33, normal(y));
        MemoryUtil.memPutByte(vertex + 34, normal(z));
        return this;
    }

    public void flush(){
        if(count == 0) return;
        // Shader serializers consume complete quads. Replay an incomplete tail normally.
        int complete = count & ~3;
        if(complete > 0) SodiumVertexSubmission.push(target, address, complete);
        if(complete < count) PackedVertexReplay.replay(target, address + (long)complete * STRIDE,
                count - complete, com.mojang.blaze3d.vertex.DefaultVertexFormat.NEW_ENTITY);
        count = 0;
    }

    @Override public void close(){
        if(target == null) return;
        try{ flush(); }
        finally{
            target = null;
            count = 0;
            var pool = POOL.get();
            if(pool.size() < 4) pool.addFirst(this);
            else MemoryUtil.memFree(memory);
        }
    }

    private static byte normal(float value){ return (byte)((int)(Math.clamp(value, -1, 1) * 127F) & 255); }
}
