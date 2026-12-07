package com.rieno.gadgetsandgizmos.lib.client.ui;

import com.rieno.gadgetsandgizmos.lib.script.ScriptTextLayout;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

// Share exact glyph advances and tab stops between editable and read-only code.
public final class ScriptTextRenderer{
    private ScriptTextRenderer(){}

    public static ScriptTextLayout.Line layout(Font font, String text){
        return ScriptTextLayout.fractionalLine(text, point -> font.getSplitter().stringWidth(Character.toString(point)));
    }

    // Draw each syntax run at its measured position without rounding individual glyphs.
    public static void drawSpan(GuiGraphics graphics, Font font, ScriptTextLayout.Line layout,
                                int start, int end, float x, float y, int color){
        String text = layout.text();
        start = Math.clamp(start, 0, text.length());
        end = Math.clamp(end, start, text.length());
        while(start < end){
            if(text.charAt(start) == '\t'){ start++; continue; }
            int tab = text.indexOf('\t', start), next = tab < 0 ? end : Math.min(end, tab);
            graphics.drawString(font, text.substring(start, next), x + (float)layout.exactX(start), y, color, false);
            start = next;
        }
    }
}
