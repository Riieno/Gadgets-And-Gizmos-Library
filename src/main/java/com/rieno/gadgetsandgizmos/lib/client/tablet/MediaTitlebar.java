package com.rieno.gadgetsandgizmos.lib.client.tablet;

import com.rieno.gadgetsandgizmos.lib.client.ui.GuiControlPreviews;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

// Fit a clickable track and playback controls between a host's clock and status.
public final class MediaTitlebar{
    private MediaTitlebar(){}

    public record Layout(TabletLayout.Rect track, TabletLayout.Rect previous, TabletLayout.Rect pause, TabletLayout.Rect next){
        public String action(double x, double y){
            if(previous.contains(x, y)) return "previous";
            if(pause.contains(x, y)) return "pause";
            if(next.contains(x, y)) return "next";
            return track.contains(x, y) ? "open" : "";
        }
    }

    public static Layout layout(int x, int y, int width, int height){
        int button = Math.max(8, height + 2);
        int controls = x + Math.max(0, width - button * 3);
        return new Layout(new TabletLayout.Rect(x, y, Math.max(0, controls - x - 4), height),
                new TabletLayout.Rect(controls, y, button, height), new TabletLayout.Rect(controls + button, y, button, height),
                new TabletLayout.Rect(controls + button * 2, y, button, height));
    }

    public static void draw(GuiGraphics graphics, Font font, Layout layout, Component title, boolean playing){
        text(graphics, font, layout.track, title, false, 0xFFFFD581);
        text(graphics, font, layout.previous, Component.literal("<"), true, 0xFFF3F7FC);
        text(graphics, font, layout.pause, Component.literal(playing ? "||" : ">"), true, 0xFFF3F7FC);
        text(graphics, font, layout.next, Component.literal(">"), true, 0xFFF3F7FC);
    }

    private static void text(GuiGraphics graphics, Font font, TabletLayout.Rect bounds, Component text, boolean centered, int color){
        GuiControlPreviews.drawFittedText(graphics, font, text, bounds.left(), bounds.top(), bounds.width(), bounds.height(), 1, color, centered);
    }
}
