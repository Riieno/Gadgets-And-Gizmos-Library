package com.rieno.gadgetsandgizmos.lib.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import java.util.ArrayList;
import java.util.List;
import java.util.Arrays;
import java.util.function.ToIntFunction;

// Retain a belt's local mesh while sampling current lighting, scroll and world transforms at each draw.
public final class LoopBeltMesh{
    private static final PoseStack IDENTITY = new PoseStack();
    private final Capture capture = new Capture();
    private Vec3 start, end;
    private Direction.Axis startAxis, endAxis;
    private float loopRadius, buildingWidth;
    private float cursor;
    private int animatedFace;
    private List<Vec3> points = List.of();
    private int[] lights = new int[0];
    private final Vector3f position = new Vector3f(), normal = new Vector3f();

    // Rebuild only when local endpoints, axes or dimensions actually change.
    public boolean update(Vec3 start, Vec3 end, Direction.Axis startAxis, Direction.Axis endAxis,
                          float loopRadius, float halfWidth){
        if(start.equals(this.start) && end.equals(this.end) && startAxis == this.startAxis && endAxis == this.endAxis
                && loopRadius == this.loopRadius && halfWidth == buildingWidth) return false;
        this.start = start; this.end = end; this.startAxis = startAxis; this.endAxis = endAxis;
        this.loopRadius = loopRadius; buildingWidth = halfWidth;
        capture.count = 0;
        points = List.of();
        build(start, end, startAxis, endAxis);
        return true;
    }

    public int vertexCount(){ return capture.count; }

    public void render(PoseStack poses, VertexConsumer consumer, float animation, float directionSign,
                       int overlay, ToIntFunction<Vec3> lighting){
        for(int idx = 0; idx < points.size(); idx++) lights[idx] = lighting.applyAsInt(points.get(idx));
        try(var batch = PackedVertexBatch.acquire(consumer)){
            VertexConsumer target = batch == null ? consumer : batch;
            var pose = poses.last();
            for(int idx = 0; idx < capture.count; idx++){
                int at = idx * Capture.STRIDE;
                float[] data = capture.data;
                pose.pose().transformPosition(data[at], data[at + 1], data[at + 2], position);
                pose.transformNormal(data[at + 5], data[at + 6], data[at + 7], normal);
                float u = data[at + 3];
                if(data[at + 9] != 0) u += animation + data[at + 8] * (directionSign - 1);
                target.addVertex(position.x, position.y, position.z, -1, u, data[at + 4], overlay,
                        lights[capture.light[idx]], normal.x, normal.y, normal.z);
            }
        }
    }

    private void build(Vec3 start, Vec3 end, Direction.Axis startAxis, Direction.Axis endAxis){
        Vec3 startAxisVector = axisVector(startAxis);
        Vec3 endAxisVector = axisVector(endAxis);

        Vec3 centerDelta = end.subtract(start);
        if(centerDelta.lengthSqr() <= 1.0E-6D){
            return;
        }
        Vec3 line = centerDelta.normalize();
        Vec3 startSide = beltSide(startAxisVector, line);
        Vec3 endSide = beltSide(endAxisVector, line);
        if(startSide.dot(endSide) < 0.0D){
            endSide = endSide.scale(-1.0D);
        }
        Vec3 startArcDirection = beltArcDirection(startAxisVector, line, startSide);
        Vec3 endArcDirection = beltArcDirection(endAxisVector, line, endSide);

        float distance = (float) centerDelta.length();
        float radius = Math.min(loopRadius, Math.max(0.08f, distance * 0.45f));

        Vec3 aTop = start.add(startSide.scale(radius));
        Vec3 bTop = end.add(endSide.scale(radius));
        Vec3 bBottom = end.subtract(endSide.scale(radius));
        Vec3 aBottom = start.subtract(startSide.scale(radius));

        List<Vec3> loopPoints = new ArrayList<>();
        loopPoints.add(aTop);
        loopPoints.add(bTop);
        appendArc(loopPoints, end, endSide, endArcDirection, radius, 0.0f, (float) Math.PI,
                Mth.clamp((int) (radius * 56.0f), 12, 32));
        loopPoints.add(bBottom);
        loopPoints.add(aBottom);
        appendArc(loopPoints, start, startSide, startArcDirection, radius, (float) Math.PI,
                (float) (Math.PI * 2.0), Mth.clamp((int) (radius * 56.0f), 12, 32));

        points = List.copyOf(loopPoints);
        lights = new int[points.size()];
        float uvCursor = 0;
        float directionSign = 1;
        for(int i = 1; i < loopPoints.size(); i++){
            Vec3 from = loopPoints.get(i - 1);
            Vec3 to = loopPoints.get(i);
            Vec3 tangent = to.subtract(from);
            if(tangent.lengthSqr() <= 1.0E-8D){
                continue;
            }

            float segmentLength = (float) tangent.length();
            int lightFrom = i - 1;
            int lightTo = i;
            Vec3 segmentCenter = from.add(to).scale(0.5D);
            Vec3 axisHint = segmentCenter.distanceToSqr(start) <= segmentCenter.distanceToSqr(end)
                    ? startAxisVector
                    : endAxisVector;
            cursor = uvCursor;
            animatedFace = 0;
            renderBeltSegment(IDENTITY, capture, from, to, axisHint, uvCursor, uvCursor + segmentLength,
                    lightFrom, lightTo, false, 0);
            uvCursor += segmentLength * directionSign;
        }
    }

    // Get the axis vector
    private static Vec3 axisVector(Direction.Axis axis){
        return switch(axis){
            case X -> new Vec3(1.0D, 0.0D, 0.0D);
            case Y -> new Vec3(0.0D, 1.0D, 0.0D);
            case Z -> new Vec3(0.0D, 0.0D, 1.0D);
        };
    }

    // Get the belt side
    private static Vec3 beltSide(Vec3 axis, Vec3 line){
        Vec3 side = axis.cross(line);
        if(side.lengthSqr() <= 1.0E-8D){
            Vec3 fallback = Math.abs(axis.y) < 0.9D
                    ? new Vec3(0.0D, 1.0D, 0.0D)
                    : new Vec3(1.0D, 0.0D, 0.0D);
            side = axis.cross(fallback);
        }
        return side.normalize();
    }

    // Get the belt arc direction
    private static Vec3 beltArcDirection(Vec3 axis, Vec3 line, Vec3 side){
        Vec3 projectedLine = line.subtract(axis.scale(line.dot(axis)));
        if(projectedLine.lengthSqr() <= 1.0E-8D){
            projectedLine = side.cross(axis);
        }
        return projectedLine.normalize();
    }

    // Add the arc
    private static void appendArc(List<Vec3> points, Vec3 center, Vec3 side, Vec3 line, float radius,
                                  float startAngle, float endAngle, int segments){
        for(int i = 1; i <= segments; i++){
            float t = i / (float) segments;
            float angle = Mth.lerp(t, startAngle, endAngle);
            double c = Math.cos(angle);
            double s = Math.sin(angle);
            Vec3 point = center
                    .add(side.scale(radius * c))
                    .add(line.scale(radius * s));
            points.add(point);
        }
    }

    // Draw the belt segment
    private void renderBeltSegment(PoseStack ms, VertexConsumer consumer, Vec3 from, Vec3 to, Vec3 axisVec,
                                          float minV, float maxV, int lightFrom, int lightTo, boolean far,
                                          int overlay){
        Vec3 delta = to.subtract(from);
        if(delta.lengthSqr() <= 1.0E-10D){
            return;
        }

        Vec3 dir = delta.normalize();
        Vec3 side = axisVec.cross(dir);
        if(side.lengthSqr() <= 1.0E-10D){
            side = dir.cross(new Vec3(0.0D, 1.0D, 0.0D));
        }
        if(side.lengthSqr() <= 1.0E-10D){
            side = dir.cross(new Vec3(1.0D, 0.0D, 0.0D));
        }
        side = side.normalize();
        Vec3 up = dir.cross(side).normalize();

        float halfWidth = buildingWidth;
        float halfThickness = halfWidth * 0.75f;
        Vec3 center = from.add(delta.scale(0.5D));
        Vec3 along = dir.scale(delta.length() * 0.5D);
        Vec3 across = side.scale(halfWidth);
        Vec3 vertical = up.scale(halfThickness);

        Vec3 p000 = center.subtract(along).subtract(across).subtract(vertical);
        Vec3 p001 = center.subtract(along).subtract(across).add(vertical);
        Vec3 p010 = center.subtract(along).add(across).subtract(vertical);
        Vec3 p011 = center.subtract(along).add(across).add(vertical);
        Vec3 p100 = center.add(along).subtract(across).subtract(vertical);
        Vec3 p101 = center.add(along).subtract(across).add(vertical);
        Vec3 p110 = center.add(along).add(across).subtract(vertical);
        Vec3 p111 = center.add(along).add(across).add(vertical);

        float uvStart = minV;
        float uvEnd = maxV;
        float widthU = 0.5f;

        renderFace(ms, consumer, p001, p101, p111, p011, uvStart, uvEnd, 0.0f, widthU, lightFrom, lightTo, overlay);
        renderFace(ms, consumer, p000, p100, p110, p010, uvStart, uvEnd, 0.0f, widthU, lightFrom, lightTo, overlay);
        renderFace(ms, consumer, p000, p100, p101, p001, uvStart, uvEnd, 0.0f, widthU, lightFrom, lightTo, overlay);
        renderFace(ms, consumer, p010, p110, p111, p011, uvStart, uvEnd, 0.0f, widthU, lightFrom, lightTo, overlay);
        renderFace(ms, consumer, p000, p001, p011, p010, 0.0f, widthU, 0.0f, widthU, lightFrom, lightTo, overlay);
        renderFace(ms, consumer, p100, p110, p111, p101, 0.0f, widthU, 0.0f, widthU, lightFrom, lightTo, overlay);
    }

    // Draw the face
    private void renderFace(PoseStack ms, VertexConsumer consumer,
                                   Vec3 a, Vec3 b, Vec3 c, Vec3 d,
                                   float minU, float maxU, float minV, float maxV,
                                   int lightFrom, int lightTo, int overlay){
        capture.anchor = cursor;
        capture.animated = animatedFace++ % 6 < 4;
        TexturedQuadWriter.drawDoubleSided(ms.last(), consumer, a, b, c, d,
                minU, maxU, minV, maxV, lightFrom, lightTo, overlay);
    }

    private static final class Capture implements VertexConsumer{
        private static final int STRIDE = 10;
        private float[] data = new float[STRIDE * 2048];
        private int[] light = new int[2048];
        private int count, at;
        private float anchor;
        private boolean animated;
        @Override public VertexConsumer addVertex(float x, float y, float z){
            at = count * STRIDE;
            if(count == light.length){ light = Arrays.copyOf(light, light.length * 2); data = Arrays.copyOf(data, data.length * 2); }
            data[at] = x; data[at + 1] = y; data[at + 2] = z;
            data[at + 8] = anchor; data[at + 9] = animated ? 1 : 0;
            count++; return this;
        }
        @Override public VertexConsumer setColor(int r, int g, int b, int a){ return this; }
        @Override public VertexConsumer setUv(float u, float v){ data[at + 3] = u; data[at + 4] = v; return this; }
        @Override public VertexConsumer setUv1(int u, int v){ return this; }
        @Override public VertexConsumer setUv2(int u, int v){ light[count - 1] = u | v << 16; return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z){
            data[at + 5] = x; data[at + 6] = y; data[at + 7] = z; return this;
        }
    }
}
