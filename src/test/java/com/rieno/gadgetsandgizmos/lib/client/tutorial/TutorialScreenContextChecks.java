package com.rieno.gadgetsandgizmos.lib.client.tutorial;

import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;

public final class TutorialScreenContextChecks{
    private TutorialScreenContextChecks(){}
    public static void run(){
        var gui = new GameGui();
        check(!TutorialScreenContext.canEdit(gui, gui, false, false), "The editor cannot open before a world/player connection is loaded");
        check(!TutorialScreenContext.canEdit(null, null, true, false), "The editor requires an open GUI");
        check(!TutorialScreenContext.canEdit(gui, new GameGui(), true, false), "Stale screen events cannot open the editor");
        check(!TutorialScreenContext.canEdit(gui, gui, true, true), "Loading overlays block editor startup");
        check(TutorialScreenContext.canEdit(gui, gui, true, false), "A custom gameplay GUI can open the editor in a joined world");
        check(gui.isPauseScreen() && TutorialScreenContext.isGameGui(gui), "Custom gameplay GUIs remain supported even when their screen pauses the game");
        check(!TutorialScreenContext.isGameGuiClass(TitleScreen.class), "The title screen is not an authoring GUI");
        check(!TutorialScreenContext.isGameGuiClass(PauseScreen.class), "The pause menu is not an authoring GUI");
        check(!TutorialScreenContext.isGameGuiClass(ChatScreen.class), "Chat is not an authoring GUI");
        check(!TutorialScreenContext.isGameGuiClass(CustomTitle.class), "Modded subclasses of menu screens remain excluded");
        check(TutorialScreenContext.isGameGuiClass(InventoryScreen.class), "Player and block container GUIs remain supported");
        check(TutorialScreenContext.isGameGuiClass(BookViewScreen.class), "Other vanilla gameplay GUIs remain supported");
        check(!TutorialScreenContext.isGameGuiClass(TutorialSandboxScreen.class), "An active tutorial sandbox cannot be edited recursively");
        System.out.println("Tutorial editor world and GUI context checks passed");
    }
    private static void check(boolean value, String message){ if(!value) throw new AssertionError(message); }
    private static final class GameGui extends Screen{ GameGui(){ super(Component.literal("Game GUI")); } }
    private static final class CustomTitle extends TitleScreen{}
}
