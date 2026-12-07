package com.rieno.gadgetsandgizmos.lib.client.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.Objects;

// Replace only the text field chrome while retaining vanilla text insets, selection and cursor placement
public final class PaintedEditBox extends EditBox{
    @FunctionalInterface public interface Painter{
        void draw(GuiGraphics graphics, int x, int y, int width, int height, boolean focused, boolean hovered);
    }

    private final Painter painter;

    public PaintedEditBox(Font font, int x, int y, int width, int height, Component message, Painter painter){
        super(font, x, y, width, height, message);
        this.painter = Objects.requireNonNull(painter);
    }

    @Override public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick){
        if(isVisible() && isBordered()) painter.draw(graphics, getX(), getY(), getWidth(), getHeight(), isFocused(), isHovered());
        super.renderWidget(graphics, mouseX, mouseY, partialTick);
    }
}
