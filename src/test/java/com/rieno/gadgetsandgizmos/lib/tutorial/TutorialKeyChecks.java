package com.rieno.gadgetsandgizmos.lib.tutorial;

import com.google.gson.JsonObject;
import com.rieno.gadgetsandgizmos.lib.client.tutorial.GuidedTutorials;
import com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialKeys;
import com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialLayer;
import com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialRegion;
import com.rieno.gadgetsandgizmos.lib.client.tutorial.TutorialSandboxScreen;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class TutorialKeyChecks{
    private TutorialKeyChecks(){}
    public static void run(){
        check(TutorialKeys.modifierOverride() == null, "Physical keyboard helpers are unchanged outside replay");
        TutorialKeys.withModifiers(2, () -> {
            check(TutorialKeys.modifierOverride() == 2, "Replayed shortcuts expose their modifiers");
            TutorialKeys.withModifiers(1, () -> check(TutorialKeys.modifierOverride() == 1, "Nested modifier scopes are supported"));
            check(TutorialKeys.modifierOverride() == 2, "Nested replay restores the outer modifiers");
        });
        check(TutorialKeys.modifierOverride() == null, "Replay does not leave synthetic modifiers held");
        try{ TutorialKeys.withModifiers(4, () -> { throw new IllegalStateException("test"); }); }
        catch(IllegalStateException expected){}
        check(TutorialKeys.modifierOverride() == null, "Modifier scopes are released after a failed shortcut");
        var tracker = new TutorialKeys.Tracker();
        tracker.press(341, 2); tracker.press(71, 2);
        check(tracker.matches("CTRL", "G"), "Ctrl plus G is detected");
        check(!tracker.matches("NONE", "G") && !tracker.matches("CTRL+SHIFT", "G"), "Modifiers match exactly");
        tracker.release(71);
        check(tracker.matches("CTRL", "G"), "A quick tap is retained until the next step");
        tracker.nextStep(); tracker.press(71, 2);
        check(tracker.matches("CTRL", "G"), "A new press can complete the next step");
        tracker.nextStep(); tracker.press(71, 2);
        check(!tracker.matches("CTRL", "G"), "Auto-repeat from an already held key does not complete a later step");
        tracker.reset(); tracker.press(71, 0); tracker.press(341, 2);
        check(tracker.matches("CTRL", "G"), "Modifier and key press order does not matter");
        tracker.reset(); tracker.press(71, 16);
        check(tracker.matches("NONE", "G"), "Caps Lock is not an extra chord modifier");
        check(TutorialKeys.parse("CTRL+SHIFT", "F9").equals(new TutorialKeys.Chord(298, 3)), "Function keys and combined modifiers parse");
        check(TutorialKeys.parse("SUPER", "ENTER").equals(new TutorialKeys.Chord(257, 8)), "Super and named keys parse");
        check(TutorialKeys.parse("INVALID", "G") == null && TutorialKeys.parse("CTRL", "") == null, "Invalid conditions never match");
        tracker.reset(); tracker.press(71, 0, false); tracker.press(71, 0);
        check(!tracker.matches("NONE", "G"), "A key pressed during setup cannot complete the step through auto-repeat");
        tracker.release(71); tracker.press(71, 0);
        check(tracker.matches("NONE", "G"), "A fresh press after setup counts");
        var screen = new EmptyScreen();
        var sandbox = new TutorialSandboxScreen(screen, GuidedTutorials.host(screen), new JsonObject(), (graphics, x, y, delta) -> {});
        var action = new GuidedTutorial.Requirement("keys_pressed", "CTRL", "G");
        check(sandbox.actionTypes().contains("keys_pressed"), "Keyboard completion is offered on any screen");
        check(sandbox.choices("action_target", "keys_pressed").stream().anyMatch(choice -> choice.value().equals("CTRL")), "The editor offers modifier choices");
        check(sandbox.choices("action_value", "keys_pressed", "CTRL").stream().anyMatch(choice -> choice.value().equals("G")), "The editor offers key choices");
        sandbox.applySetup(new GuidedTutorial.Setup("key", "71", "2"));
        check(!sandbox.test(action), "Setup key events do not satisfy player completion");
        sandbox.keyPressed(341, 0, 2); sandbox.keyPressed(71, 0, 2);
        check(sandbox.test(action), "Actual player key events satisfy the condition");
        sandbox.clearKeyPresses(); sandbox.keyPressed(71, 0, 2);
        check(!sandbox.test(action), "Key completion is scoped to the active step");
        sandbox.keyReleased(71, 0, 2); sandbox.keyPressed(71, 0, 2);
        check(sandbox.test(action), "Releasing and pressing again creates a new step action");
        mouseChecks();
        System.out.println("Tutorial keyboard and mouse combination checks passed");
    }
    private static void mouseChecks(){
        check(TutorialKeys.keyCode("MOUSE_LEFT") != TutorialKeys.keyCode("LEFT"), "Mouse and keyboard direction codes are distinct");
        check(TutorialKeys.parse("CTRL", "Left click").equals(new TutorialKeys.Chord(TutorialKeys.mouseButtonCode(0), 2)), "Readable mouse names parse with modifiers");
        check(TutorialKeys.keyCode("GLFW_MOUSE_BUTTON_RIGHT") == TutorialKeys.mouseButtonCode(1), "GLFW mouse aliases parse");
        check(TutorialKeys.parse("NONE", "MOUSE_9") == null && TutorialKeys.mouseButtonCode(-1) == -1, "Invalid mouse buttons never match");
        var tracker = new TutorialKeys.Tracker();
        for(int button = 0; button < 8; button++){
            tracker.reset();
            String name = switch(button){ case 0 -> "MOUSE_LEFT"; case 1 -> "MOUSE_RIGHT"; case 2 -> "MOUSE_MIDDLE"; default -> "MOUSE_" + (button + 1); };
            tracker.press(TutorialKeys.mouseButtonCode(button), 3);
            tracker.release(TutorialKeys.mouseButtonCode(button));
            check(tracker.matches("CTRL+SHIFT", name), "Every mouse button retains a quick click with modifiers");
            check(!tracker.matches("CTRL", name), "Mouse modifiers match exactly");
        }
        tracker.reset(); tracker.press(71, 0); tracker.nextStep(); tracker.press(TutorialKeys.mouseButtonCode(0), 0);
        check(!tracker.matches("NONE", "G"), "A mouse click does not re-trigger a keyboard key held from an earlier step");
        tracker.reset(); tracker.press(TutorialKeys.mouseButtonCode(0), 0); tracker.nextStep(); tracker.press(71, 0);
        check(!tracker.matches("NONE", "MOUSE_LEFT"), "A keyboard press does not re-trigger a mouse button held from an earlier step");
        tracker.reset(); tracker.press(TutorialKeys.mouseButtonCode(1), 0); tracker.press(344, 1);
        check(!tracker.matches("SHIFT", "MOUSE_RIGHT"), "Modifiers pressed after a click do not retroactively modify it");
        var layer = new MouseLayer();
        var sandbox = new InputSandbox(new EmptyScreen(), layer);
        var left = new GuidedTutorial.Requirement("keys_pressed", "CTRL", "MOUSE_LEFT");
        var right = new GuidedTutorial.Requirement("keys_pressed", "SHIFT+ALT", "MOUSE_RIGHT");
        check(sandbox.choices("action_value", "keys_pressed", "CTRL").stream().anyMatch(choice -> choice.value().equals("MOUSE_LEFT") && choice.label().equals("Left click")), "The editor offers a labelled left-click choice");
        check(sandbox.choices("action_value", "keys_pressed", "NONE").stream().anyMatch(choice -> choice.value().equals("MOUSE_RIGHT")), "The editor offers a right-click choice");
        TutorialKeys.withModifiers(2, () -> sandbox.applySetup(new GuidedTutorial.Setup("click", "button", "")));
        check(!sandbox.test(left), "Synthetic setup clicks do not complete player conditions");
        TutorialKeys.withModifiers(2, () -> {
            check(TutorialKeys.currentModifiers() == 2, "Mouse input samples modifiers without requiring a preceding key event");
            sandbox.mouseClicked(10, 10, 0);
        });
        check(sandbox.test(left) && !sandbox.test(right), "Actual left clicks use the modifiers sampled at click time");
        sandbox.clearKeyPresses();
        TutorialKeys.withModifiers(2, () -> sandbox.mouseClicked(10, 10, 0));
        check(!sandbox.test(left), "A held mouse button does not complete the next step");
        layer.consume = true;
        sandbox.mouseReleased(10, 10, 0);
        layer.consume = false;
        TutorialKeys.withModifiers(2, () -> sandbox.mouseClicked(10, 10, 0));
        sandbox.mouseReleased(10, 10, 0);
        check(sandbox.test(left), "Mouse release is tracked even when the tutorial controls consume it");
        sandbox.clearKeyPresses();
        TutorialKeys.withModifiers(5, () -> sandbox.mouseClicked(10, 10, 1));
        sandbox.mouseReleased(10, 10, 1);
        check(sandbox.test(right) && !sandbox.test(left), "Right clicks support combined modifiers and quick release");
        sandbox.clearKeyPresses(); layer.consume = true;
        TutorialKeys.withModifiers(2, () -> sandbox.mouseClicked(10, 10, 0));
        sandbox.keyPressed(341, 0, 2);
        sandbox.mouseReleased(10, 10, 0);
        sandbox.keyReleased(341, 0, 0);
        check(!sandbox.test(left), "Clicks on tutorial controls do not complete mouse conditions, even if modifiers change");
        layer.consume = false; layer.accept = false;
        TutorialKeys.withModifiers(2, () -> sandbox.mouseClicked(10, 10, 0));
        sandbox.mouseReleased(10, 10, 0);
        check(!sandbox.test(left), "Clicks outside allowed interaction areas do not complete mouse conditions");
        layer.accept = true;
        TutorialIsolation.run(() -> TutorialKeys.withModifiers(2, () -> sandbox.mouseClicked(10, 10, 0)));
        sandbox.mouseReleased(10, 10, 0);
        check(!sandbox.test(left), "Isolated programmatic clicks cannot complete a mouse condition");
    }
    private static final class MouseLayer implements TutorialLayer{
        boolean consume, accept = true;
        @Override public void render(GuiGraphics graphics, int x, int y, float delta){}
        @Override public boolean mouseClicked(double x, double y, int button){ return consume; }
        @Override public boolean mouseReleased(double x, double y, int button){ return consume; }
        @Override public boolean accepts(double x, double y){ return accept; }
    }
    private static final class InputSandbox extends TutorialSandboxScreen{
        InputSandbox(Screen screen, TutorialLayer layer){ super(screen, GuidedTutorials.host(screen), new JsonObject(), layer); width = 640; height = 480; }
        @Override public Map<String, TutorialRegion> targets(){ return Map.of("button", new TutorialRegion(0, 0, 20, 20)); }
    }
    private static void check(boolean value, String message){ if(!value) throw new AssertionError(message); }
    private static final class EmptyScreen extends Screen{ EmptyScreen(){ super(Component.literal("Keys")); } }
}
