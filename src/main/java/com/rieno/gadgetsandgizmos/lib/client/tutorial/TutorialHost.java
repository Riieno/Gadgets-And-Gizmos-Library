package com.rieno.gadgetsandgizmos.lib.client.tutorial;

import com.google.gson.JsonObject;
import com.rieno.gadgetsandgizmos.lib.tutorial.GuidedTutorial;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import java.util.List;
import java.util.Map;

// Implement on a screen or register an adapter through GuidedTutorials.register.
public interface TutorialHost{
    ResourceLocation tutorialScreenId();
    default ResourceLocation tutorialBlockId(){ return null; }
    // Every tutorial screen this host can present in its sandbox, such as one per tab, so tutorial lists can start them here
    default java.util.Set<ResourceLocation> tutorialScreenIds(){ return java.util.Set.of(tutorialScreenId()); }

    // Return a detached instance of the real screen; null overlays the live screen without forwarding input
    default Screen createTutorialSandbox(JsonObject settings){ return null; }

    // Named regions in this screen's GUI pixels, queried on the sandbox instance
    default Map<String, TutorialRegion> tutorialTargets(){ return Map.of(); }

    // Screen-specific action types tested on the sandbox instance
    default List<String> tutorialActionTypes(){ return List.of(); }
    default boolean testTutorialAction(GuidedTutorial.Requirement action){ return false; }

    // Snapshot and restore the sandbox so a step can start from prepared state such as a built graph
    default JsonObject captureTutorialState(){ return null; }
    default void restoreTutorialState(JsonObject state){}

    // Screen-specific setup actions run on the sandbox instance when a step starts, such as opening a modal
    default List<String> tutorialSetupTypes(){ return List.of(); }
    default boolean applyTutorialSetup(GuidedTutorial.Setup setup){ return false; }

    // Authoring dropdown values for a field ("setup_target", "setup_value", "action_target", "action_value", "demo") and type
    default List<TutorialChoice> tutorialChoices(String field, String type){ return List.of(); }
    // Values that depend on the chosen target, such as the options of one node setting
    default List<TutorialChoice> tutorialChoices(String field, String type, String target){ return tutorialChoices(field, type); }
    // Plain-language description of what an action or setup type expects, for field ("action" or "setup") and type
    default String tutorialHelp(String field, String type){ return ""; }

    // Screen-specific demo keys, such as linker targets; entries are {"value", "label"} objects under each key
    default List<String> tutorialDemoKeys(){ return List.of(); }
    default boolean applyTutorialDemo(String key, com.google.gson.JsonArray entries){ return false; }

    // Text fields the screen draws itself, such as inside modals, by target id with their current text, so the text actions
    // and setups can use them like discovered text widgets
    default Map<String, String> tutorialTextFields(){ return Map.of(); }
    // Named quantities a step can wait for with the generic "count" action, such as groups, assigned blocks or list rows
    default List<TutorialChoice> tutorialCounters(){ return List.of(); }
    // Current value of one of tutorialCounters, or -1 when this screen does not know the counter
    default int tutorialCount(String counter){ return -1; }

    // What on this screen can render a schematic, such as a ship preview; a "schematic" setup's value picks one
    default List<TutorialChoice> tutorialSchematicRenderers(){ return List.of(); }
    // Build a practice scene from a datapack schematic for a "schematic" setup; renderer is one of
    // tutorialSchematicRenderers, or blank for the first
    default boolean applyTutorialSchematic(com.rieno.gadgetsandgizmos.lib.tutorial.TutorialSchematic schematic, String option){ return false; }

    // Release held input before the sandbox replaces this screen, then refresh subscriptions afterwards
    default void tutorialSuspended(){}
    default void tutorialResumed(){}
}
