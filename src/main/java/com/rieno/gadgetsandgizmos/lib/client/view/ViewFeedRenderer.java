package com.rieno.gadgetsandgizmos.lib.client.view;

import com.mojang.blaze3d.vertex.PoseStack;
import com.rieno.gadgetsandgizmos.lib.client.render.HologramRenderScope;
import com.rieno.gadgetsandgizmos.lib.client.render.StyledText;
import com.rieno.gadgetsandgizmos.lib.client.ui.HudWidgetRenderer;
import com.rieno.gadgetsandgizmos.lib.view.ViewReference;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import org.jetbrains.annotations.Nullable;

// Draw a camera feed inside a host's transformed element bounds
public final class ViewFeedRenderer{
    private ViewFeedRenderer(){}

    // Flush GUI geometry around the captured scene's independent render type
    public static void draw(GuiGraphics graphics, Font font, @Nullable ViewReference ref,
                            int x, int y, int width, int height){
        if(HologramRenderScope.isActive()) return;
        if(width <= 0 || height <= 0) return;
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        background(HudWidgetRenderer.gui(graphics, font), width, height);
        graphics.pose().popPose();
        graphics.flush();
        graphics.pose().pushPose();
        boolean ready;
        try{
            graphics.pose().translate(x, y, 0);
            ready = ref != null && ViewSceneRenderer.drawFitted(ref, width, height, 0,
                    graphics.pose(), graphics.bufferSource());
            graphics.flush();
        }finally{
            graphics.pose().popPose();
        }
        if(ready) return;
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        placeholder(HudWidgetRenderer.gui(graphics, font), font, ref, width, height);
        graphics.pose().popPose();
    }

    // Keep letterboxed feeds and unavailable cameras identical in GUI and world widgets
    public static void background(HudWidgetRenderer.Canvas canvas, int width, int height){
        canvas.quad(0, 0, 0, height, width, height, width, 0, 0xFF101A20, 0);
    }

    // Share the unavailable-feed reason between displays, widgets and inspectors.
    public static net.minecraft.network.chat.Component unavailableMessage(@Nullable ViewReference ref){
        if(ref != null && net.minecraft.client.Minecraft.getInstance().level != null
                && !ref.isInDimension(net.minecraft.client.Minecraft.getInstance().level))
            return net.minecraft.network.chat.Component.translatable("gadgetsngizmos.camera.cross_dimension");
        return net.minecraft.network.chat.Component.literal(ref == null ? "Camera unavailable" : "Waiting for camera");
    }

    public static void placeholder(HudWidgetRenderer.Canvas canvas, Font font, @Nullable ViewReference ref,
                                   int width, int height){
        if(height < font.lineHeight) return;
        var lines = StyledText.wrap(font, unavailableMessage(ref).getString(), "regular", Math.max(1, width - 8));
        float scale = Math.min(1, height / (float)Math.max(1, lines.size() * font.lineHeight));
        double lineHeight = font.lineHeight * scale;
        double top = (height - lines.size() * lineHeight) / 2.0;
        for(int idx = 0; idx < lines.size(); idx++){
            var line = lines.get(idx);
            canvas.text(line, (width - font.width(line) * scale) / 2.0, top + idx * lineHeight, scale, 0xFFB2C7D0);
        }
    }

    // Request world-mounted feeds only while their depth-tested surfaces are visible
    public static boolean drawSurface(@Nullable ViewReference ref, int width, int height, float z,
                                      PoseStack stack, MultiBufferSource buffers){
        return !HologramRenderScope.isActive() && ref != null && width > 0 && height > 0
                && ViewSceneRenderer.drawVisibleFitted(ref, width, height, z, stack, buffers);
    }

    // Fill only uncovered bars so the background cannot compete with the feed's depth
    public static boolean drawSurface(HudWidgetRenderer.Canvas canvas, Font font, @Nullable ViewReference ref,
                                      int width, int height, float z, PoseStack stack, MultiBufferSource buffers){
        return drawSurface(canvas, font, ref, width, height, z, stack, buffers, true, net.minecraft.client.renderer.LightTexture.FULL_BRIGHT);
    }
    public static boolean drawSurface(HudWidgetRenderer.Canvas canvas, Font font, @Nullable ViewReference ref,
                                      int width, int height, float z, PoseStack stack, MultiBufferSource buffers, boolean emissive, int light){
        if(HologramRenderScope.isActive() || width <= 0 || height <= 0) return false;
        boolean ready = emissive ? drawSurface(ref, width, height, z, stack, buffers)
                : ref != null && ViewSceneRenderer.drawVisibleFitted(ref, width, height, z, stack, buffers, light);
        if(!ready){
            background(canvas, width, height);
            placeholder(canvas, font, ref, width, height);
            return false;
        }
        var viewport = ViewSceneRenderer.fittedViewport(ref, width, height);
        double right = viewport.x() + viewport.width(), bottom = viewport.y() + viewport.height();
        if(viewport.y() > 0) canvas.quad(0, 0, 0, viewport.y(), width, viewport.y(), width, 0, 0xFF101A20, 0);
        if(bottom < height) canvas.quad(0, bottom, 0, height, width, height, width, bottom, 0xFF101A20, 0);
        if(viewport.x() > 0) canvas.quad(0, viewport.y(), 0, bottom, viewport.x(), bottom, viewport.x(), viewport.y(), 0xFF101A20, 0);
        if(right < width) canvas.quad(right, viewport.y(), right, bottom, width, bottom, width, viewport.y(), 0xFF101A20, 0);
        return true;
    }
}
