package com.rieno.gadgetsandgizmos.lib.client.tutorial;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
// Warm graphite controls shared by playback and companion authoring tools.
public final class TutorialTheme{
    public static final int BACKGROUND = 0xFF0D1215, PANEL = 0xFF11181B, RAISED = 0xFF202A2F;
    public static final int BORDER = 0xFF59666B, TEXT = 0xFFE8E0CD, MUTED = 0xFFC7C0B2, ACCENT = 0xFFC6873F;
    private TutorialTheme(){}
    public static void panel(GuiGraphics g, int x, int y, int w, int h){
        g.fill(x, y, x + w, y + h, BORDER); g.fill(x + 1, y + 1, x + w - 1, y + h - 1, PANEL);
    }
    public static Button button(Font font, String label, int x, int y, int w, Runnable action){
        return new Button(x, y, w, 20, Component.literal(label), b -> action.run(), text -> text.get()){
            @Override public void renderWidget(GuiGraphics g, int mx, int my, float delta){
                panel(g, getX(), getY(), getWidth(), getHeight());
                if(isHoveredOrFocused()) g.fill(getX() + 1, getY() + 1, getX() + getWidth() - 1, getY() + getHeight() - 1, RAISED);
                g.drawCenteredString(font, getMessage(), getX() + getWidth() / 2, getY() + 6, active ? TEXT : BORDER);
            }
        };
    }
    public static void outline(GuiGraphics g, int x, int y, int w, int h){
        g.fill(x, y, x + w, y + 2, ACCENT); g.fill(x, y + h - 2, x + w, y + h, ACCENT);
        g.fill(x, y, x + 2, y + h, ACCENT); g.fill(x + w - 2, y, x + w, y + h, ACCENT);
    }
}
