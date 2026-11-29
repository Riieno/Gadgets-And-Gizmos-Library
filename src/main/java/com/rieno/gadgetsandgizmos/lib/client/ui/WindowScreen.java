package com.rieno.gadgetsandgizmos.lib.client.ui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

// Center a fixed-size window and render its content before the vanilla widgets
public abstract class WindowScreen extends Screen{
    protected int guiLeft;
    protected int guiTop;
    private int windowWidth;
    private int windowHeight;

    protected WindowScreen(Component title){ super(title); }

    protected final void setWindowSize(int width, int height){ windowWidth = width; windowHeight = height; }

    @Override public boolean isPauseScreen(){ return false; }

    @Override protected void init(){
        guiLeft = (width - windowWidth) / 2;
        guiTop = (height - windowHeight) / 2;
        super.init();
    }
    @Override public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick){
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        renderWindow(graphics, mouseX, mouseY, partialTick);
    }
    protected abstract void renderWindow(GuiGraphics graphics, int mouseX, int mouseY, float partialTick);
}
