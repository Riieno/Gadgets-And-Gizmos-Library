package com.rieno.gadgetsandgizmos.lib.client.tutorial;

import com.google.gson.JsonObject;
import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialRuntime;
import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialRuntimeBridge;
import com.rieno.gadgetsandgizmos.lib.tutorial.GuidedTutorial;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import java.util.LinkedHashMap;
import java.util.Map;

// Let a mod start tutorials for its GUI from anywhere, such as a tutorial list, when the screen the player is on cannot present
// them itself. The launched screen is a detached copy shown inside the sandbox, so ending the tutorial returns to the origin.
public final class TutorialLaunchers{
    public interface Launcher{
        boolean supports(GuidedTutorial tutorial);
        // A new screen instance to play the tutorial on; it never replaces the player's real screen
        Screen create(GuidedTutorial tutorial, JsonObject settings);
    }
    private static final Map<ResourceLocation, Launcher> LAUNCHERS = new LinkedHashMap<>();
    private TutorialLaunchers(){}

    public static void register(ResourceLocation id, Launcher launcher){
        if(LAUNCHERS.putIfAbsent(id, launcher) != null) throw new IllegalArgumentException("Duplicate tutorial launcher: " + id);
        if(!TutorialRuntime.active()) TutorialRuntimeBridge.forwardLauncher(id, launcher, TutorialRuntime.SELF);
    }
    public static Launcher find(GuidedTutorial tutorial){
        for(var launcher : LAUNCHERS.values()) if(launcher.supports(tutorial)) return launcher;
        return null;
    }
}
