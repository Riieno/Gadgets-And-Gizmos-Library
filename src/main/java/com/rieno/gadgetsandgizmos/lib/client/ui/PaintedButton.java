package com.rieno.gadgetsandgizmos.lib.client.ui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import java.util.Objects;

// Keep native focus, input and narration while delegating the complete control artwork to its host.
public final class PaintedButton extends Button{
    private final GuiButtonPainter painter;
    public PaintedButton(int x, int y, int width, int height, Component message, OnPress onPress, GuiButtonPainter painter){
        super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
        this.painter = Objects.requireNonNull(painter);
    }
    @Override protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick){
        painter.draw(graphics, this, isHoveredOrFocused(), partialTick);
    }
}
