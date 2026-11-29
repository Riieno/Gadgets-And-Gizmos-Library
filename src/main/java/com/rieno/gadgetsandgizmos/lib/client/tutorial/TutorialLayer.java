package com.rieno.gadgetsandgizmos.lib.client.tutorial;

import net.minecraft.client.gui.GuiGraphics;

// Paint over a sandboxed screen and decide which input may reach it.
public interface TutorialLayer{
    enum Reason{ RESTORED, REPLACED, FAILED }

    default void attached(TutorialSandboxScreen screen){}
    void render(GuiGraphics graphics, int mouseX, int mouseY, float delta);

    // Pointer input outside accepted areas is swallowed before it reaches the sandbox
    default boolean accepts(double mouseX, double mouseY){ return true; }
    default boolean acceptsKeys(){ return true; }

    // Return true to consume input for the layer's own controls
    default boolean mouseClicked(double mouseX, double mouseY, int button){ return false; }
    default boolean mouseReleased(double mouseX, double mouseY, int button){ return false; }
    default boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY){ return false; }
    default boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY){ return false; }
    default boolean keyPressed(int key, int scan, int modifiers){ return false; }
    default boolean keyReleased(int key, int scan, int modifiers){ return false; }
    default boolean charTyped(char ch, int modifiers){ return false; }
    default void tick(){}
    default void resized(){}
    default void closed(Reason reason){}
}
