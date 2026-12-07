package com.rieno.gadgetsandgizmos.lib.client.graph;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

// Render a graph-space collaborator after the host applies its viewport and scope transform.
public final class GraphCollaboratorCursor{
    private GraphCollaboratorCursor(){}

    public static void render(GuiGraphics graphics, Font font, String name, int x, int y, int color){
        // A constant-size circular marker stays readable at every graph zoom.
        for(int row = -5; row <= 5; row++){
            int outer = (int)Math.floor(Math.sqrt(25 - row * row));
            graphics.fill(x - outer, y + row, x + outer + 1, y + row + 1, 0xFF101820);
            if(Math.abs(row) <= 4){
                int inner = (int)Math.floor(Math.sqrt(16 - row * row));
                graphics.fill(x - inner, y + row, x + inner + 1, y + row + 1, color | 0xFF000000);
            }
        }
        int width = font.width(name) + 8;
        graphics.fill(x + 9, y + 6, x + 9 + width, y + 18, 0xDD101820);
        graphics.fill(x + 9, y + 6, x + 11, y + 18, color | 0xFF000000);
        graphics.drawString(font, name, x + 14, y + 8, color | 0xFF000000, false);
    }
}
