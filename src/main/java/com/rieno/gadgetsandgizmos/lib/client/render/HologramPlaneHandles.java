package com.rieno.gadgetsandgizmos.lib.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.rieno.gadgetsandgizmos.lib.display.HologramPlane;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// Draw only wrench-edit handles; the widget canvas itself remains transparent
public final class HologramPlaneHandles{
    public static final double MOVE_OFFSET = .02;
    private HologramPlaneHandles(){}
    public static void render(HologramPlane plane, PoseStack poses, MultiBufferSource buffers, @Nullable HologramPlane.Handle selected){
        render(plane, poses, buffers, selected, plane.center().add(plane.normal()));
    }
    // Keep the arrows on the viewer's side, including when editing the reverse face.
    public static Vec3 moveOrigin(HologramPlane plane, Vec3 viewer){
        double side = viewer.subtract(plane.center()).dot(plane.normal()) < 0 ? -1 : 1;
        return plane.center().add(plane.normal().scale(side * MOVE_OFFSET));
    }
    public static void render(HologramPlane plane, PoseStack poses, MultiBufferSource buffers,
                              @Nullable HologramPlane.Handle selected, Vec3 viewer){
        var vertices = buffers.getBuffer(RenderType.debugQuads());
        for(var handle : HologramPlane.Handle.values()){
            int color = handle == selected ? 0xFFF6D57A : 0xDD64D9EB;
            if(handle == HologramPlane.Handle.MOVE){ move(plane, poses, vertices, color, viewer); continue; }
            var size = plane.handleHalfExtents(handle);
            cuboid(poses, vertices, color, plane.corner(handle), plane.right().scale(size.x), plane.up().scale(size.y), plane.normal().scale(size.z));
        }
    }
    static void cuboid(PoseStack poses, VertexConsumer vertices, int color, Vec3 center, Vec3 right, Vec3 up, Vec3 normal){
        for(int sign : new int[]{-1, 1}){
            Vec3 face = center.add(normal.scale(sign));
            quad(poses, vertices, color, face.subtract(right).subtract(up), face.add(right).subtract(up), face.add(right).add(up), face.subtract(right).add(up));
            face = center.add(right.scale(sign));
            quad(poses, vertices, color, face.subtract(normal).subtract(up), face.add(normal).subtract(up), face.add(normal).add(up), face.subtract(normal).add(up));
            face = center.add(up.scale(sign));
            quad(poses, vertices, color, face.subtract(right).subtract(normal), face.add(right).subtract(normal), face.add(right).add(normal), face.subtract(right).add(normal));
        }
    }
    private static void move(HologramPlane plane, PoseStack poses, VertexConsumer vertices, int color, Vec3 viewer){
        double r = plane.moveRadius();
        var origin = moveOrigin(plane, viewer);
        rectangle(plane, origin, poses, vertices, color, -r * .75, -r * .09, r * .75, r * .09);
        rectangle(plane, origin, poses, vertices, color, -r * .09, -r * .75, r * .09, r * .75);
        for(int sign : new int[]{-1, 1}){
            arrow(plane, origin, poses, vertices, color, sign * r, 0, sign * r * .55, r * .32, sign * r * .55, -r * .32);
            arrow(plane, origin, poses, vertices, color, 0, sign * r, r * .32, sign * r * .55, -r * .32, sign * r * .55);
        }
    }
    private static void rectangle(HologramPlane p, Vec3 origin, PoseStack poses, VertexConsumer v, int color, double x1, double y1, double x2, double y2){
        quad(poses, v, color, at(p, origin, x1, y1), at(p, origin, x2, y1), at(p, origin, x2, y2), at(p, origin, x1, y2));
    }
    private static void arrow(HologramPlane p, Vec3 origin, PoseStack poses, VertexConsumer v, int color, double x1, double y1, double x2, double y2, double x3, double y3){
        Vec3 tip = at(p, origin, x1, y1);
        quad(poses, v, color, tip, at(p, origin, x2, y2), at(p, origin, x3, y3), tip);
    }
    private static Vec3 at(HologramPlane p, Vec3 origin, double x, double y){ return origin.add(p.right().scale(x)).add(p.up().scale(y)); }
    private static void quad(PoseStack poses, VertexConsumer vertices, int color, Vec3 a, Vec3 b, Vec3 c, Vec3 d){
        for(Vec3 point : new Vec3[]{a, b, c, d}) vertices.addVertex(poses.last().pose(), (float)point.x, (float)point.y, (float)point.z).setColor(color);
    }
}
