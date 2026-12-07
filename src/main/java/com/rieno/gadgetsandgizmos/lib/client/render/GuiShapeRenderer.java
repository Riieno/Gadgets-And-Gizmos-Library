package com.rieno.gadgetsandgizmos.lib.client.render;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.joml.Matrix4f;

import java.io.IOException;

// Batch analytic GUI curves with a one-pixel coverage transition at every zoom
public final class GuiShapeRenderer extends RenderStateShard{
    private static final ResourceLocation SHADER_ID = ResourceLocation.fromNamespaceAndPath("gadgetsngizmos", "gui_shape");
    private static ShaderInstance shader;
    private static final RenderType TYPE = RenderType.create("gadgetsngizmos_gui_shape", DefaultVertexFormat.NEW_ENTITY,
            VertexFormat.Mode.QUADS, 1536, false, false, RenderType.CompositeState.builder()
                    .setShaderState(new ShaderStateShard(() -> shader)).setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setDepthTestState(LEQUAL_DEPTH_TEST).setCullState(NO_CULL).createCompositeState(false));
    private static final ThreadLocal<double[]> RASTER = new ThreadLocal<>();

    private GuiShapeRenderer(){ super("gadgetsngizmos_gui_shape", () -> {}, () -> {}); }

    public static void registerShader(RegisterShadersEvent evt) throws IOException{
        evt.registerShader(new ShaderInstance(evt.getResourceProvider(), SHADER_ID, DefaultVertexFormat.NEW_ENTITY), val -> shader = val);
    }

    // Retain the projected surface's pixel density without changing the player's GUI scale
    public static void withRasterScale(double x, double y, Runnable draw){
        if(!Double.isFinite(x) || !Double.isFinite(y) || x <= 0 || y <= 0) throw new IllegalArgumentException("Invalid GUI raster scale");
        var prev = RASTER.get();
        RASTER.set(new double[]{x, y});
        try{ draw.run(); }
        finally{ if(prev == null) RASTER.remove(); else RASTER.set(prev); }
    }

    public static void roundedRect(GuiGraphics graphics, double x, double y, double width, double height, double radius, int color){
        shape(graphics, x, y, width, height, radius, 0, color);
    }

    public static void topRoundedRect(GuiGraphics graphics, double x, double y, double width, double height, double radius, int color){
        shape(graphics, x, y, width, height, radius, 1, color);
    }

    public static void circle(GuiGraphics graphics, double x, double y, double radius, int color){
        shape(graphics, x - radius, y - radius, radius * 2, radius * 2, radius, 0, color);
    }

    public static void diamond(GuiGraphics graphics, double x, double y, double radius, int color){
        shape(graphics, x - radius, y - radius, radius * 2, radius * 2, 0, 2, color);
    }

    // Shade a soft raised surface without allocating a blur framebuffer
    public static void roundedShadow(GuiGraphics graphics, double x, double y, double width, double height, double radius, double blur, int color){
        shape(graphics, x, y, width, height, radius, (int)Math.round(Math.clamp(blur, 0, 511) * 8) << 2, color);
    }

    private static void shape(GuiGraphics graphics, double x, double y, double width, double height, double radius, int mode, int color){
        if(width <= 0 || height <= 0 || color >>> 24 == 0) return;
        if(!Double.isFinite(x + y + width + height + radius)) return;
        double halfX = width / 2, halfY = height / 2;
        int sizeX = (int)Math.round(halfX * 8), sizeY = (int)Math.round(halfY * 8);
        if(sizeX > Short.MAX_VALUE || sizeY > Short.MAX_VALUE) throw new IllegalArgumentException("GUI shape exceeds 8191 units");
        int r = (int)Math.round(Math.clamp(radius, 0, Math.min(halfX, halfY)) * 8);
        Matrix4f pose = graphics.pose().last().pose();
        var raster = RASTER.get();
        double scaleX = raster == null ? Minecraft.getInstance().getWindow().getGuiScale() : raster[0];
        double scaleY = raster == null ? scaleX : raster[1];
        double scale = Math.min(Math.hypot(pose.m00() * scaleX, pose.m01() * scaleY), Math.hypot(pose.m10() * scaleX, pose.m11() * scaleY));
        double fringe = (mode >> 2) / 8.0 + Math.max(1, 1 / Math.max(0.001, scale));
        double right = halfX + fringe, bottom = halfY + fringe;
        var vertices = graphics.bufferSource().getBuffer(TYPE);
        vertex(vertices, pose, x + halfX, y + halfY, -right, -bottom, sizeX, sizeY, r, mode, color);
        vertex(vertices, pose, x + halfX, y + halfY, -right, bottom, sizeX, sizeY, r, mode, color);
        vertex(vertices, pose, x + halfX, y + halfY, right, bottom, sizeX, sizeY, r, mode, color);
        vertex(vertices, pose, x + halfX, y + halfY, right, -bottom, sizeX, sizeY, r, mode, color);
    }

    private static void vertex(VertexConsumer vertices, Matrix4f pose, double x, double y, double u, double v,
                               int width, int height, int radius, int mode, int color){
        vertices.addVertex(pose, (float)(x + u), (float)(y + v), 0).setColor(color)
                .setUv((float)u, (float)v).setUv1(width, height).setUv2(radius, mode).setNormal(0, 0, 1);
    }
}
