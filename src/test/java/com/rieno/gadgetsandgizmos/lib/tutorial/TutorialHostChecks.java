package com.rieno.gadgetsandgizmos.lib.tutorial;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.rieno.gadgetsandgizmos.lib.client.tutorial.GuidedTutorials;
import com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialChoice;
import com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialDemo;
import com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialHost;
import com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialRegion;
import com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialSandboxScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import java.util.List;
import java.util.Map;

// Exercise adapter hooks through the sandbox API without launching the game client.
public final class TutorialHostChecks{
    private TutorialHostChecks(){}
    public static void run(){
        net.neoforged.fml.loading.LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        GuidedTutorials.register(ResourceLocation.parse("tutorial_checks:panels"), screen -> screen instanceof Panel panel ? new Host(panel) : null);
        var first = new Panel();
        var sandbox = new Sandbox(first);
        check(sandbox.actionTypes().contains("panel_open") && sandbox.setupTypes().contains("open_panel"), "Adapter action and setup types reach the sandbox");
        check(sandbox.choices("setup_target", "open_panel").getFirst().value().equals("routing"), "Adapter choices are offered");
        check(sandbox.help("setup", "open_panel").equals("Open a panel"), "Adapter help is offered");
        check(sandbox.applySetup(new GuidedTutorial.Setup("open_panel", "routing", "")), "Adapter setup runs");
        check(sandbox.test(new GuidedTutorial.Requirement("panel_open", "routing", "")), "Adapter completion runs");
        check(sandbox.test(new GuidedTutorial.Requirement("target_visible", "panel/routing", "")), "Custom panels are visible targets");
        check(!sandbox.test(new GuidedTutorial.Requirement("target_hidden", "panel/routing", "")), "Visible panels are not hidden");
        check(sandbox.test(new GuidedTutorial.Requirement("screen_open", "tutorial_checks:panel", "")), "Adapter screen IDs are recognized");
        check(sandbox.test(new GuidedTutorial.Requirement("screen_open", Panel.class.getName(), "")), "Class names identify screens");
        check(!sandbox.test(new GuidedTutorial.Requirement("screen_open", "tutorial_checks:other", "")), "Other screens do not complete");
        check(sandbox.test(new GuidedTutorial.Requirement("text_equals", "panel/name", "routing")), "Adapter text fields are read");
        check(sandbox.test(new GuidedTutorial.Requirement("count", "panels", "=1")), "Adapter counters are read");
        var state = sandbox.captureState();
        first.panel = "";
        check(sandbox.test(new GuidedTutorial.Requirement("target_hidden", "panel/routing", "")), "Closing a panel changes visibility");
        check(sandbox.restoreState(state) && first.panel.equals("routing"), "Adapter state restores panel navigation");
        var legacy = new JsonObject(); legacy.add("navigation", new JsonArray()); legacy.addProperty("panel", "legacy");
        check(sandbox.restoreState(legacy) && first.panel.equals("legacy"), "Legacy host-owned navigation fields are not interpreted as generic snapshots");
        first.panel = "routing";
        var second = new Panel();
        sandbox.current = second;
        check(!sandbox.test(new GuidedTutorial.Requirement("target_visible", "panel/routing", "")), "The current child screen supplies targets");
        check(sandbox.applySetup(new GuidedTutorial.Setup("open_panel", "config", "")) && second.panel.equals("config") && first.panel.equals("routing"), "Setup affects the current child, preserving its parent");
        check(TutorialDemo.keys(second).contains("panels"), "Adapter demo keys are offered");
        var demo = new JsonObject(); demo.add("panels", new JsonArray());
        check(sandbox.applyDemo(demo) == 0 && second.panel.equals("demo"), "Adapter demo hooks run");
        var prepared = GuidedTutorial.fromJson("{\"version\":2,\"title\":\"Panel\",\"screen\":\"tutorial_checks:panel\",\"steps\":[{\"id\":\"open\",\"title\":\"Open\",\"state\":{\"host\":{\"panel\":\"routing\"}}}]}").steps().getFirst();
        check(sandbox.prepare(prepared) == 0 && sandbox.preparing(), "Restored view state waits for its first render");
        check(!sandbox.test(new GuidedTutorial.Requirement("panel_open", "routing", "")), "Completion waits for the prepared screen to render");
        sandbox.cancelPreparation();
        check(!sandbox.preparing(), "Changing steps cancels pending preparation");
        System.out.println("Tutorial host adapter checks passed");
    }
    private static void check(boolean value, String message){ if(!value) throw new AssertionError(message); }
    private static final class Panel extends Screen{
        String panel = "";
        Panel(){ super(Component.literal("Panel screen")); }
    }
    private static final class Sandbox extends TutorialSandboxScreen{
        Screen current;
        Sandbox(Screen screen){ super(screen, GuidedTutorials.host(screen), new JsonObject(), (graphics, x, y, delta) -> {}); current = screen; }
        @Override public Screen sandbox(){ return current; }
    }
    private record Host(Panel panel) implements TutorialHost{
        @Override public ResourceLocation tutorialScreenId(){ return ResourceLocation.parse("tutorial_checks:panel"); }
        @Override public Map<String, TutorialRegion> tutorialTargets(){ return panel.panel.isEmpty() ? Map.of() : Map.of("panel/" + panel.panel, new TutorialRegion(1, 2, 30, 40)); }
        @Override public List<String> tutorialActionTypes(){ return List.of("panel_open"); }
        @Override public List<String> tutorialSetupTypes(){ return List.of("open_panel"); }
        @Override public boolean applyTutorialSetup(GuidedTutorial.Setup setup){ panel.panel = setup.target(); return true; }
        @Override public boolean testTutorialAction(GuidedTutorial.Requirement action){ return action.type().equals("panel_open") && panel.panel.equals(action.target()); }
        @Override public List<TutorialChoice> tutorialChoices(String field, String type){ return List.of(TutorialChoice.of("routing")); }
        @Override public String tutorialHelp(String field, String type){ return "Open a panel"; }
        @Override public Map<String, String> tutorialTextFields(){ return Map.of("panel/name", panel.panel); }
        @Override public int tutorialCount(String counter){ return panel.panel.isEmpty() ? 0 : 1; }
        @Override public List<TutorialChoice> tutorialCounters(){ return List.of(TutorialChoice.of("panels")); }
        @Override public JsonObject captureTutorialState(){ var state = new JsonObject(); state.addProperty("panel", panel.panel); return state; }
        @Override public void restoreTutorialState(JsonObject state){ panel.panel = state.get("panel").getAsString(); }
        @Override public List<String> tutorialDemoKeys(){ return List.of("panels"); }
        @Override public boolean applyTutorialDemo(String key, JsonArray entries){ panel.panel = "demo"; return true; }
    }
}
