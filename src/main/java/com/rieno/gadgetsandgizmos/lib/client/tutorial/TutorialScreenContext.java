package com.rieno.gadgetsandgizmos.lib.client.tutorial;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

// Authoring requires the current gameplay GUI in a joined world, without a loading overlay.
public final class TutorialScreenContext{
    private TutorialScreenContext(){}

    public static boolean canEdit(Screen screen){
        var client = Minecraft.getInstance();
        return client != null && canEdit(screen, client.screen,
                client.level != null && client.player != null && client.getConnection() != null, client.getOverlay() != null);
    }
    static boolean canEdit(Screen screen, Screen current, boolean worldLoaded, boolean loading){
        return worldLoaded && !loading && screen != null && screen == current && isGameGui(screen);
    }
    public static boolean isGameGui(Screen screen){ return screen != null && isGameGuiClass(screen.getClass()); }

    static boolean isGameGuiClass(Class<?> type){
        if(!Screen.class.isAssignableFrom(type)) return false;
        if(AbstractContainerScreen.class.isAssignableFrom(type)) return true;
        for(var current = type; current != null && current != Screen.class; current = current.getSuperclass()){
            String name = current.getName();
            if(current.getSimpleName().equals("TutorialSandboxScreen")) return false;
            if(name.startsWith("net.minecraft.client.gui.screens.") && !name.startsWith("net.minecraft.client.gui.screens.inventory.")) return false;
            if(name.startsWith("net.neoforged.fml.client.gui.") || name.startsWith("net.neoforged.neoforge.client.gui.")) return false;
        }
        return true;
    }
}
