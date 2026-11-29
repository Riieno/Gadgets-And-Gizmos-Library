package com.rieno.gadgetsandgizmos.lib.client.render;

import net.minecraft.client.gui.GuiGraphics;
import java.util.UUID;

// Render and interact with an optional hosted diagram through a dependency-free contract
public interface DiagramRenderer{
    default boolean render(GuiGraphics graphics, int x, int y, int width, int height,
                          int mouseX, int mouseY, float partialTick,
                          UUID requestedSubLevel, DiagramDataSource data){ return false; }
    default boolean mouseClicked(int x, int y, int width, int height, double mouseX, double mouseY, int btn,
                                UUID requestedSubLevel, DiagramDataSource data){ return false; }
    default boolean mouseReleased(int x, int y, int width, int height, double mouseX, double mouseY, int btn,
                                 UUID requestedSubLevel, DiagramDataSource data){ return false; }
    default boolean mouseDragged(int x, int y, int width, int height, double mouseX, double mouseY, int btn,
                                double dragX, double dragY, UUID requestedSubLevel, DiagramDataSource data){ return false; }
    default boolean mouseScrolled(int x, int y, int width, int height, double mouseX, double mouseY,
                                 double scrollX, double scrollY, UUID requestedSubLevel, DiagramDataSource data){ return false; }
    default void tickHosted(UUID requestedSubLevel, DiagramDataSource data){}
    default void close(){}
}
