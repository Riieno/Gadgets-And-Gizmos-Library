package com.rieno.gadgetsandgizmos.lib.tutorial;

import com.rieno.gadgetsandgizmos.lib.client.tutorial.GuidedTutorials;
import com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialNavigation;
import com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialRegion;
import com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialSandboxScreen;
import com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialScreenProperties;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import com.google.gson.JsonObject;
import java.util.Map;
import java.util.UUID;

// Reproduce panels that stay inside one Screen and replace every control's identity when rebuilt.
public final class TutorialDynamicViewChecks{
    private TutorialDynamicViewChecks(){}
    public static void run() throws Exception{
        var original = new DynamicScreen();
        var firstProperties = TutorialScreenProperties.inspect(original);
        check(firstProperties.get("modifier.tab").options().equals(java.util.List.of("CONFIG", "ROUTING", "DISCOVERY")), "Tab choices come from the nested GUI enum");
        check(firstProperties.get("modifier.modifying").value().equals("false"), "Closed panels expose their open flag");
        check(!firstProperties.containsKey("modifier.stateLabel") && !firstProperties.containsKey("apiToken"), "Transient IDs and unrelated text are not offered as GUI state");
        check(firstProperties.keySet().stream().noneMatch(key -> key.startsWith("world.")), "Unrelated objects are not traversed");
        var replacement = new DynamicScreen();
        check(!original.id.equals(replacement.id) && firstProperties.keySet().equals(TutorialScreenProperties.inspect(replacement).keySet()), "State paths survive component reconstruction");
        var sandbox = new Sandbox(original);
        sandbox.mouseClicked(25, 25, 0);
        sandbox.mouseReleased(25, 25, 0);
        sandbox.mouseClicked(125, 25, 0);
        sandbox.mouseReleased(125, 25, 0);
        check(sandbox.test(new GuidedTutorial.Requirement("state_equals", "modifier.modifying", "true")), "Generic completion detects an open dynamic panel");
        check(sandbox.test(new GuidedTutorial.Requirement("state_equals", "modifier.tab", "ROUTING")), "Generic completion detects the routing tab");
        check(sandbox.choices("action_value", "state_equals", "modifier.tab").size() == 3, "The editor offers all tab values");
        var captured = sandbox.captureState();
        check(captured.has("navigation") && captured.getAsJsonArray("navigation").size() == 2, "Capture retains the route to the current tab");
        UUID oldId = sandbox.current.id;
        check(sandbox.restoreState(captured) && !oldId.equals(sandbox.current.id) && !sandbox.current.modifier.modifying, "Restore creates a fresh screen instead of keeping live component IDs");
        sandbox.frame(); sandbox.frame(); sandbox.frame();
        check(!sandbox.preparing() && sandbox.preparationFailures() == 0, "Navigation completes after the resulting view renders");
        check(sandbox.current.modifier.modifying && sandbox.current.modifier.tab == Tab.ROUTING, "Captured setup reopens the correct panel and tab with new UUIDs");
        var recaptured = sandbox.captureState();
        check(recaptured.getAsJsonArray("navigation").size() == 2, "Replayed navigation can be captured again");
        var step = new GuidedTutorial.Step("routing", "Routing", "", "free", "button", java.util.List.of(), null, null,
                captured, null, java.util.List.of(), java.util.List.of(new GuidedTutorial.Requirement("state_equals", "modifier.tab", "ROUTING")));
        var tutorial = new GuidedTutorial(2, "Dynamic", GuidedTutorials.genericScreenId(original), null, null, null, null, null, null, java.util.List.of(step));
        var exported = GuidedTutorial.fromJson(tutorial.toJson()).steps().getFirst();
        sandbox.prepare(exported);
        sandbox.frame(); sandbox.frame(); sandbox.frame();
        check(sandbox.current.modifier.modifying && sandbox.current.modifier.tab == Tab.ROUTING, "Exported step state replays the navigation route");
        sandbox.current.modifier.modifying = false;
        check(!sandbox.test(new GuidedTutorial.Requirement("state_equals", "modifier.modifying", "true")), "Closing a panel changes its open-state completion");
        var direct = TutorialNavigation.point("click", Map.of("widget/button", new TutorialRegion(20, 20, 40, 20)), 25, 25, "right", 640, 480);
        var point = TutorialNavigation.resolve(direct, Map.of("widget/button", new TutorialRegion(120, 120, 80, 40)), 800, 600);
        check(point.x() == 130 && point.y() == 130 && point.argument().equals("right"), "Recorded click offsets follow a resized named control");
        check(TutorialNavigation.resolve(direct, Map.of(), 640, 480) != null, "Recreated targets retain an input-position fallback");
        System.out.println("Dynamic GUI state and navigation checks passed");
    }
    private static void check(boolean value, String message){ if(!value) throw new AssertionError(message); }
    private enum Tab{ CONFIG, ROUTING, DISCOVERY }
    private static final class ForeignWorld{ boolean loaded = true; }
    private static final class DynamicScreen extends Screen{
        final UUID id = UUID.randomUUID();
        final String apiToken = "not a GUI state field";
        final ForeignWorld world = new ForeignWorld();
        final Modifier modifier = new Modifier();
        DynamicScreen(){ super(Component.literal("Dynamic GUI")); }
        @Override public boolean mouseClicked(double x, double y, int button){
            if(!modifier.modifying && x >= 20 && x < 50 && y >= 20 && y < 40){ modifier.modifying = true; return true; }
            if(modifier.modifying && x >= 120 && x < 150 && y >= 20 && y < 40){ modifier.tab = Tab.ROUTING; return true; }
            return false;
        }
        private final class Modifier{
            boolean modifying;
            Tab tab = Tab.CONFIG;
            final String stateLabel = UUID.randomUUID().toString();
            final Object cycle = this;
        }
    }
    private static final class Sandbox extends TutorialSandboxScreen{
        DynamicScreen current;
        Sandbox(DynamicScreen screen){ super(screen, GuidedTutorials.host(screen), new JsonObject(), (graphics, x, y, delta) -> {}); current = screen; width = 640; height = 480; }
        @Override public Screen sandbox(){ return current; }
        @Override public void reset(JsonObject settings){ cancelPreparation(); current = new DynamicScreen(); }
        @Override public Map<String, TutorialRegion> targets(){
            return current.modifier.modifying ? Map.of("widget/" + current.id, new TutorialRegion(120, 20, 30, 20))
                    : Map.of("widget/" + current.id, new TutorialRegion(20, 20, 30, 20));
        }
        void frame() throws Exception{
            var pending = TutorialSandboxScreen.class.getDeclaredField("setupRenderPending"); pending.setAccessible(true); pending.setBoolean(this, false);
            var advance = TutorialSandboxScreen.class.getDeclaredMethod("advanceSetup"); advance.setAccessible(true); advance.invoke(this);
        }
    }
}
