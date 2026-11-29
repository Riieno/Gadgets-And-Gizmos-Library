package com.rieno.gadgetsandgizmos.lib.client.ui;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS                                                        
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

// Draw common controller buttons and panels using library-owned sprites
public final class ControllerPanels{
    private ControllerPanels(){}


    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           Constants
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Keep shared screen sprites and active colors in one place
    public static final ResourceLocation SPRITE_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("gadgetsngizmos", "textures/gui/controller_sprites.png");
    private static final int SPRITE_MAP_W = 298, SPRITE_MAP_H = 328;
    public static final ResourceLocation PANEL_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("gadgetsngizmos", "textures/gui/controller_panel.png");
    public static final ResourceLocation CONTROLS_TEXTURE =
            ResourceLocation.fromNamespaceAndPath("gadgetsngizmos", "textures/gui/controls.png");

    private static final int BTN_SRC_Y = 90, BTN_SRC_H = 14;
    private static final int BTN_L_SRC_X = 9,  BTN_L_SRC_W = 14;
    private static final int BTN_M_SRC_X = 38;
    private static final int BTN_R_SRC_X = 56, BTN_R_SRC_W = 15;

    public static final int BANNER_TITLE_COLOR = 0xFFFFFF;
    public static final int LABEL_COLOR        = 0xDDD3C3;

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           FUNCTIONS                                                       
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Draw the text button
    public static void renderTextButton(GuiGraphics graphics, Font font, int x, int y,
                                        int width, int height, Component text,
                                        boolean hovered, boolean active, boolean green){
        renderTextButton(graphics, font, x, y, width, height, text, hovered, active, green, 0xF3EEE4, 0x6A6A6A, true);
    }

    // Draw the text button with the selected text colors
    public static void renderTextButton(GuiGraphics graphics, Font font, int x, int y,
                                        int width, int height, Component text,
                                        boolean hovered, boolean active, boolean green,
                                        int activeTextColor, int inactiveTextColor){
        renderTextButton(graphics, font, x, y, width, height, text, hovered, active, green,
                activeTextColor, inactiveTextColor, true);
    }

    // Draw the stretched button sprites and optional inactive shade
    public static void renderTextButton(GuiGraphics graphics, Font font, int x, int y,
                                        int width, int height, Component text,
                                        boolean hovered, boolean active, boolean green,
                                        int activeTextColor, int inactiveTextColor, boolean darkenWhenInactive){
        if(!active && darkenWhenInactive) graphics.fill(x, y, x + width, y + height, 0xAA160A05);
        graphics.blit(SPRITE_TEXTURE, x, y, BTN_L_SRC_W, height,
                BTN_L_SRC_X, BTN_SRC_Y, BTN_L_SRC_W, BTN_SRC_H, SPRITE_MAP_W, SPRITE_MAP_H);
        int midLeft = x + BTN_L_SRC_W;
        int midRight = x + width - BTN_R_SRC_W;
        if(midRight > midLeft){
            graphics.blit(SPRITE_TEXTURE, midLeft, y, midRight - midLeft, height,
                    BTN_M_SRC_X, BTN_SRC_Y, 1, BTN_SRC_H, SPRITE_MAP_W, SPRITE_MAP_H);
        }
        graphics.blit(SPRITE_TEXTURE, x + width - BTN_R_SRC_W, y, BTN_R_SRC_W, height,
                BTN_R_SRC_X, BTN_SRC_Y, BTN_R_SRC_W, BTN_SRC_H, SPRITE_MAP_W, SPRITE_MAP_H);
        if(hovered) graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, 0x22FFFFFF);
        int col = active ? activeTextColor : inactiveTextColor;
        graphics.drawCenteredString(font, text, x + width / 2, y + (height - 8) / 2, col);
    }
}
