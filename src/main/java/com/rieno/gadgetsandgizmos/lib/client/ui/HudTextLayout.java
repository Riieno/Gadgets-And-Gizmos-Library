package com.rieno.gadgetsandgizmos.lib.client.ui;

import com.rieno.gadgetsandgizmos.lib.client.render.StyledText;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;

import java.util.List;

// Measure styled text consistently in screen and world canvases
public record HudTextLayout(List<Component> lines, float scale, int height){
    public HudTextLayout{ lines = List.copyOf(lines); }

    public static HudTextLayout create(Font font, String text, String fontStyle, int width,
                                       int minimumHeight, double scale, boolean wrap){
        float textScale = (float)(Double.isFinite(scale) ? Math.max(.05, scale) : 1);
        int available = Math.max(1, (int)Math.floor(width / textScale + .01));
        String label = text == null ? "" : text;
        List<Component> lines = wrap ? StyledText.wrap(font, label, fontStyle, available)
                : List.of(StyledText.fit(font, label, fontStyle, available));
        return new HudTextLayout(lines, textScale,
                Math.max(minimumHeight, (int)Math.ceil(lines.size() * font.lineHeight * textScale)));
    }

    public void draw(HudWidgetRenderer.Canvas canvas, Font font, int color){
        for(int idx = 0; idx < lines.size(); idx++)
            canvas.text(lines.get(idx), 0, idx * font.lineHeight * scale, scale, color);
    }
}
