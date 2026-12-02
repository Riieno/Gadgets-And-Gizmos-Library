package com.rieno.gadgetsandgizmos.lib.client.ui;

import com.mojang.blaze3d.vertex.PoseStack;
import com.rieno.gadgetsandgizmos.lib.display.HologramPlane;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.joml.Quaternionf;
import java.util.function.UnaryOperator;

// Keep canvas pixels at a fixed world size with foreground layers facing out of the plane.
public final class HologramPlaneCanvasRenderer{
    public static final float CONTENT_DEPTH = -.01F, LAYER_STEP = -.0002F, TEXT_DEPTH = -.03F;
    private HologramPlaneCanvasRenderer(){}
    public static HudWidgetRenderer.Canvas surface(PoseStack poses, MultiBufferSource buffers, Font font){
        return surface(poses, buffers, font, true, LightTexture.FULL_BRIGHT);
    }
    public static int light(boolean emissive, int ambient){ return emissive ? LightTexture.FULL_BRIGHT : ambient; }
    public static HudWidgetRenderer.Canvas surface(PoseStack poses, MultiBufferSource buffers, Font font, boolean emissive, int ambient){
        int light = light(emissive, ambient);
        return emissive ? HudWidgetRenderer.surface(poses, buffers, font, CONTENT_DEPTH, LAYER_STEP, TEXT_DEPTH, light)
                : HudWidgetRenderer.litSurface(poses, buffers, font, CONTENT_DEPTH, LAYER_STEP, TEXT_DEPTH, light);
    }
    public static void render(PoseStack poses, HologramPlane plane, ListTag elements,
                              UnaryOperator<CompoundTag> resolve, WidgetCanvasRenderer.ElementPainter painter){
        poses.pushPose();
        try{
            poses.translate(plane.center().x, plane.center().y, plane.center().z);
            poses.mulPose(new Quaternionf(plane.orientation()));
            float scale = 1F / HologramPlane.PIXELS_PER_BLOCK;
            poses.scale(scale, -scale, -scale);
            WidgetCanvasRenderer.render(poses, plane.canvasLayout(), elements, false, resolve, painter);
        }finally{ poses.popPose(); }
    }
}
