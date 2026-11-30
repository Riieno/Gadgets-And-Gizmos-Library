package com.rieno.gadgetsandgizmos.lib.client.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.List;

// Stack persistent notices above a toolbar using the owning screen's painted toast frame
public final class PersistentToastStack{
    private PersistentToastStack(){}
    @FunctionalInterface public interface Background{ void draw(GuiGraphics graphics, int x, int y, int width); }
    public static int draw(GuiGraphics graphics, Font font, List<String> messages, int left, int right, int bottom,
            int rowHeight, int gap, int color, Background background){
        int offset = 0;
        int maxWidth = Math.max(1, right - left - 16);
        for(String message : messages){
            int width = Math.min(maxWidth, Math.max(64, font.width(message) + 24));
            int x = left + (right - left - width) / 2;
            int y = bottom - rowHeight - offset;
            background.draw(graphics, x, y, width);
            float scale = Math.min(1F, Math.max(1, width - 24F) / Math.max(1, font.width(message)));
            graphics.pose().pushPose();
            graphics.pose().translate(x + width / 2F, y + (rowHeight - 8 * scale) / 2F, 0);
            graphics.pose().scale(scale, scale, 1);
            graphics.drawString(font, message, -font.width(message) / 2, 0, color, false);
            graphics.pose().popPose();
            offset += rowHeight + gap;
        }
        return offset;
    }
}
