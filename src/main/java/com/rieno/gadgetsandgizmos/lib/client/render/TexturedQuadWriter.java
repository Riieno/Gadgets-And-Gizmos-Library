package com.rieno.gadgetsandgizmos.lib.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

// Submit complete quad vertices through Minecraft's optimized consumer API
public final class TexturedQuadWriter{
    private static final ThreadLocal<Vector3f> SCRATCH = ThreadLocal.withInitial(Vector3f::new);
    private TexturedQuadWriter(){}

    // Preserve both windings, lighting and UVs while transforming each position once
    public static void drawDoubleSided(PoseStack.Pose pose, VertexConsumer consumer,
                                      Vec3 a, Vec3 b, Vec3 c, Vec3 d,
                                      float minU, float maxU, float minV, float maxV,
                                      int lightFrom, int lightTo, int overlay){
        double abx = b.x - a.x, aby = b.y - a.y, abz = b.z - a.z;
        double adx = d.x - a.x, ady = d.y - a.y, adz = d.z - a.z;
        double x = aby * adz - abz * ady, y = abz * adx - abx * adz, z = abx * ady - aby * adx;
        double length = Math.sqrt(x * x + y * y + z * z);
        if(length < 1.0E-4D){ x = 0; y = 1; z = 0; }
        else{ x /= length; y /= length; z /= length; }
        var scratch = SCRATCH.get();
        pose.transformNormal((float)x, (float)y, (float)z, scratch);
        float nx = scratch.x, ny = scratch.y, nz = scratch.z;
        pose.transformNormal((float)-x, (float)-y, (float)-z, scratch);
        float bnx = scratch.x, bny = scratch.y, bnz = scratch.z;
        var matrix = pose.pose();
        matrix.transformPosition((float)a.x, (float)a.y, (float)a.z, scratch);
        float ax = scratch.x, ay = scratch.y, az = scratch.z;
        matrix.transformPosition((float)b.x, (float)b.y, (float)b.z, scratch);
        float bx = scratch.x, by = scratch.y, bz = scratch.z;
        matrix.transformPosition((float)c.x, (float)c.y, (float)c.z, scratch);
        float cx = scratch.x, cy = scratch.y, cz = scratch.z;
        matrix.transformPosition((float)d.x, (float)d.y, (float)d.z, scratch);
        float dx = scratch.x, dy = scratch.y, dz = scratch.z;

        consumer.addVertex(ax, ay, az, -1, minU, minV, overlay, lightFrom, nx, ny, nz);
        consumer.addVertex(bx, by, bz, -1, maxU, minV, overlay, lightFrom, nx, ny, nz);
        consumer.addVertex(cx, cy, cz, -1, maxU, maxV, overlay, lightTo, nx, ny, nz);
        consumer.addVertex(dx, dy, dz, -1, minU, maxV, overlay, lightTo, nx, ny, nz);
        consumer.addVertex(dx, dy, dz, -1, minU, maxV, overlay, lightTo, bnx, bny, bnz);
        consumer.addVertex(cx, cy, cz, -1, maxU, maxV, overlay, lightTo, bnx, bny, bnz);
        consumer.addVertex(bx, by, bz, -1, maxU, minV, overlay, lightFrom, bnx, bny, bnz);
        consumer.addVertex(ax, ay, az, -1, minU, minV, overlay, lightFrom, bnx, bny, bnz);
    }
}
