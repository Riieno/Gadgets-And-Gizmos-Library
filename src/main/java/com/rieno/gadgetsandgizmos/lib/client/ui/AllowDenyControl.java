package com.rieno.gadgetsandgizmos.lib.client.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

// Draw two mutually exclusive choices on one selector row
public final class AllowDenyControl{
    public static final int WIDTH = 104;
    private AllowDenyControl(){}

    public static void draw(GuiGraphics graphics, Font font, int right, int y, boolean allow){
        radio(graphics, font, right - WIDTH, y, "ALLOW", allow, 0xFF79D99C);
        radio(graphics, font, right - WIDTH / 2, y, "DENY", !allow, 0xFFF08B88);
    }

    // Use the same two columns for drawing and pointer selection
    public static boolean selectsAllow(double mouseX, int right){ return mouseX < right - WIDTH / 2; }

    private static void radio(GuiGraphics graphics, Font font, int x, int y, String label, boolean selected, int color){
        int edge = selected ? color : 0xFF91A9B8;
        graphics.fill(x + 2, y + 4, x + 5, y + 5, edge);
        graphics.fill(x + 2, y + 10, x + 5, y + 11, edge);
        graphics.fill(x, y + 6, x + 1, y + 9, edge);
        graphics.fill(x + 6, y + 6, x + 7, y + 9, edge);
        graphics.fill(x + 1, y + 5, x + 2, y + 6, edge);
        graphics.fill(x + 5, y + 5, x + 6, y + 6, edge);
        graphics.fill(x + 1, y + 9, x + 2, y + 10, edge);
        graphics.fill(x + 5, y + 9, x + 6, y + 10, edge);
        if(selected) graphics.fill(x + 2, y + 6, x + 5, y + 9, color);
        graphics.drawString(font, label, x + 10, y + 5, selected ? color : 0xFF91A9B8, false);
    }
}
