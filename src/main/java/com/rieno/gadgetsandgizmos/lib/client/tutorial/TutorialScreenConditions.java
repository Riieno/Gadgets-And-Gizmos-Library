package com.rieno.gadgetsandgizmos.lib.client.tutorial;

import com.rieno.gadgetsandgizmos.lib.tutorial.GuidedTutorial;
import net.minecraft.client.gui.screens.Screen;
import java.util.List;
import java.util.Map;

// Conditions shared by tutorial runtimes for screens, custom panels and discovered controls.
public final class TutorialScreenConditions{
    public static final List<String> TYPES = List.of("screen_open", "target_visible", "target_hidden", "state_equals");
    private TutorialScreenConditions(){}

    public static boolean test(Screen screen, TutorialHost host, Map<String, TutorialRegion> targets, GuidedTutorial.Requirement action){
        String target = action.target();
        if(target.isBlank()) return false;
        return switch(action.type()){
            case "state_equals" -> TutorialScreenProperties.matches(screen, target, action.value());
            case "screen_open" -> target.equals(host.tutorialScreenId().toString())
                    || target.equals(GuidedTutorials.genericScreenId(screen).toString()) || target.equals(screen.getClass().getName());
            case "target_visible" -> targets.containsKey(target) && !targets.get(target).empty();
            case "target_hidden" -> !targets.containsKey(target) || targets.get(target).empty();
            default -> false;
        };
    }
    public static List<TutorialChoice> choices(Screen screen, TutorialHost host, Map<String, TutorialRegion> targets, String type){
        if(type.equals("state_equals")) return TutorialScreenProperties.inspect(screen).values().stream()
                .map(property -> new TutorialChoice(property.path(), property.path() + " (now " + property.value() + ")")).toList();
        if(type.equals("screen_open")) return List.of(new TutorialChoice(host.tutorialScreenId().toString(),
                screen.getTitle().getString() + " (" + screen.getClass().getSimpleName() + ")"));
        if(type.equals("target_visible") || type.equals("target_hidden")) return targets.keySet().stream().filter(TutorialRenderTargets::preferred).map(TutorialChoice::of).toList();
        return List.of();
    }
    public static String help(String type){
        return switch(type){
            case "state_equals" -> "Target: a named GUI state field, including nested panels. Value: its required boolean, tab enum, number or text. Require a panel's open flag as well as its tab to distinguish an open tab from a closed panel's retained selection.";
            case "screen_open" -> "Passes while the shown screen matches the target screen ID or full Java class name. For an in-screen panel or tab, use a named target or a screen-specific action.";
            case "target_visible" -> "Passes while the named target is visible on the shown screen.";
            case "target_hidden" -> "Passes while the named target is absent. Enter or pick its ID before closing the panel.";
            default -> "";
        };
    }
}
