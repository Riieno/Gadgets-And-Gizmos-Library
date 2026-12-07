package com.rieno.gadgetsandgizmos.lib.client.tutorial;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import com.rieno.gadgetsandgizmos.lib.tutorial.GuidedTutorial;
import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialSetupQueue;
import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialIsolation;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

// Show a detached real screen instance with a tutorial layer above it. The original screen is suspended without its
// removal hooks, and every call into the sandbox runs isolated so packets, container closes and screen changes stay local.
public class TutorialSandboxScreen extends Screen{

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        CONSTANTS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    public static final List<String> GENERIC_ACTIONS = java.util.stream.Stream.concat(List.of("clicked", "text_equals", "text_contains", "slot_contains", "count", "keys_pressed").stream(), TutorialScreenConditions.TYPES.stream()).toList();
    public static final List<String> GENERIC_SETUP = List.of("click", "type", "scroll", "key", "schematic");
    private static final float LAYER_DEPTH = 3000;
    private static TutorialSandboxScreen dispatching;
    private final Screen original;
    private final TutorialHost host;
    private Screen renderedScreen;
    private TutorialRenderTargets.Recording renderedTargets = TutorialRenderTargets.Recording.EMPTY;
    private final List<Screen> stack = new ArrayList<>();
    private final Set<String> clicked = new LinkedHashSet<>();
    private final TutorialKeys.Tracker keyPresses = new TutorialKeys.Tracker();
    private final TutorialNavigation navigation = new TutorialNavigation();
    private final TutorialSetupQueue setupQueue = new TutorialSetupQueue();
    private boolean setupRenderPending;
    private int preparationFailures;
    private TutorialLayer layer;
    private JsonObject settings;
    private boolean live, closed, pointerForwarded;

    public TutorialSandboxScreen(Screen original, TutorialHost host, JsonObject settings, TutorialLayer layer){
        super(original.getTitle());
        this.original = original; this.host = host; this.layer = layer;
        this.settings = settings == null ? new JsonObject() : settings.deepCopy();
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        FUNCTIONS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Replace the current screen without calling its removal or save hooks
    public boolean open(){
        var mc = Minecraft.getInstance();
        if(mc.screen != original) throw new IllegalStateException("A tutorial sandbox requires the current screen");
        try{
            init(mc, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
            host.tutorialSuspended();
            KeyMapping.releaseAll();
            mc.screen = this;
            layer.attached(this);
            return true;
        }catch(RuntimeException err){
            fail(err);
            return false;
        }
    }
    public Screen original(){ return original; }
    public TutorialHost host(){ return host; }
    // Resolve the current detached screen through the same adapters used to launch it.
    public TutorialHost sandboxHost(){ return GuidedTutorials.host(sandbox()); }
    public JsonObject settings(){ return settings.deepCopy(); }
    public TutorialLayer layer(){ return layer; }
    public boolean closed(){ return closed; }

    // True when input reaches a detached instance instead of only viewing the live screen
    public boolean interactive(){ return !live; }

    // The screen currently shown under the layer, including screens opened by the sandbox
    public Screen sandbox(){ return stack.isEmpty() ? original : stack.getLast(); }

    // Swap the painted layer, for example between authoring and preview
    public void layer(TutorialLayer next){
        cancelPreparation();
        layer = next;
        next.attached(this);
    }

    // Discard sandbox state and build a fresh detached instance
    public void reset(JsonObject next){
        disposeSandbox();
        settings = next == null ? new JsonObject() : next.deepCopy();
        build();
    }

    // Named host targets override discovered widget names
    public Map<String, TutorialRegion> targets(){
        var captured = renderedScreen == sandbox() ? renderedTargets : TutorialRenderTargets.Recording.EMPTY;
        var res = new LinkedHashMap<>(captured.regions());
        res.putAll(renderedScreen == sandbox() ? TutorialTargets.widgetRegions(sandbox(), captured.widgets()) : TutorialTargets.widgetRegions(sandbox()));
        res.putAll(TutorialMenus.slotTargets(sandbox()));
        res.putAll(isolate(sandboxHost()::tutorialTargets));
        // Rendered semantic marks retain clipping when the host also publishes their layout bounds.
        captured.regions().forEach((id, region) -> { if(!id.startsWith(TutorialRenderTargets.PREFIX)) res.put(id, region); });
        res.values().removeIf(TutorialRegion::empty);
        return res;
    }
    public List<String> actionTypes(){
        var res = new ArrayList<>(GENERIC_ACTIONS);
        isolate(sandboxHost()::tutorialActionTypes).forEach(type -> { if(!res.contains(type)) res.add(type); });
        return List.copyOf(res);
    }
    public boolean test(GuidedTutorial.Requirement action){
        if(preparing()) return false;
        if(action.type().equals("keys_pressed")) return keyPresses.matches(action.target(), action.value());
        if(TutorialScreenConditions.TYPES.contains(action.type()))
            return TutorialScreenConditions.test(sandbox(), sandboxHost(), action.type().equals("screen_open") ? Map.of() : targets(), action);
        String text = action.type().startsWith("text_") ? textOf(action.target()) : null;
        if(text != null) return action.type().equals("text_equals") ? text.equals(action.value()) : !action.value().isEmpty() && text.contains(action.value());
        if(action.type().equals("clicked") && clicked.contains(action.target())) return true;
        if(action.type().equals("slot_contains") && TutorialMenus.menu(sandbox()) != null)
            return TutorialDemo.matches(TutorialDemo.slotItem(sandbox(), action.target()), action.value());
        if(action.type().equals("count")){
            int value = count(action.target());
            return value >= 0 && compare(value, action.value());
        }
        return isolate(() -> sandboxHost().testTutorialAction(action));
    }

    // Named quantities the "count" action can wait for: item totals of a container screen, then the screen's own counters
    public List<TutorialChoice> counters(){
        var res = new ArrayList<TutorialChoice>();
        var shown = sandbox();
        if(TutorialMenus.menu(shown) != null){
            res.add(new TutorialChoice("items/container", "Items in the screen's own slots"));
            res.add(new TutorialChoice("items/player", "Items in the player slots"));
        }
        var host = GuidedTutorials.host(shown);
        if(host != null) res.addAll(isolate(host::tutorialCounters));
        return List.copyOf(res);
    }
    // Current value of a counter, or -1 when the screen does not know it
    public int count(String counter){
        String id = counter == null ? "" : counter.strip();
        var shown = sandbox();
        if(id.equals("items/container") || id.equals("items/player")) return TutorialMenus.itemCount(shown, id.equals("items/player"));
        var host = GuidedTutorials.host(shown);
        return host == null ? -1 : isolate(() -> host.tutorialCount(id));
    }
    // "3" or ">=3" means at least 3 and blank means at least 1; "=0", ">2", "<5" and "<=5" compare as written
    public static boolean compare(int count, String rule){
        String text = rule == null ? "" : rule.replace(" ", "");
        String op = ">=";
        for(String candidate : List.of(">=", "<=", "==", ">", "<", "=")){
            if(text.startsWith(candidate)){ op = candidate; text = text.substring(candidate.length()); break; }
        }
        int target;
        try{ target = text.isEmpty() ? 1 : Integer.parseInt(text); }
        catch(NumberFormatException err){ return false; }
        return switch(op){
            case ">" -> count > target;
            case "<" -> count < target;
            case "<=" -> count <= target;
            case "=", "==" -> count == target;
            default -> count >= target;
        };
    }
    public Set<String> clickedTargets(){ return Set.copyOf(clicked); }
    public void clearKeyPresses(){ keyPresses.nextStep(); }

    // Custom hosts keep their own snapshots. Other screens retain the input route to their current panel and tab.
    public JsonObject captureState(){
        if(live) return null;
        var shown = sandbox();
        var res = new JsonObject();
        var state = isolate(GuidedTutorials.host(shown)::captureTutorialState);
        if(state != null && !state.isEmpty()) res.add("host", state.deepCopy());
        else{
            var route = navigation.snapshot();
            if(route == null) return null;
            res.addProperty("navigation_version", 1);
            res.add("navigation", route);
        }
        var widgets = isolate(() -> TutorialScreenState.capture(shown));
        if(!widgets.isEmpty()) res.add("widgets", widgets);
        return res.isEmpty() ? null : res;
    }
    // Navigation snapshots reopen the view on a fresh sandbox before restoring the view's widget state.
    public boolean restoreState(JsonObject state){
        if(live || state == null) return false;
        if(!state.has("navigation_version")) return restoreSections(state);
        var actions = new ArrayList<GuidedTutorial.Setup>();
        try{ appendNavigation(state, actions); }
        catch(RuntimeException err){ LogUtils.getLogger().warn("Could not restore tutorial navigation", err); return false; }
        if(live || closed) return false;
        setupQueue.begin(actions);
        setupRenderPending = true;
        return !closed;
    }
    private void appendNavigation(JsonObject state, List<GuidedTutorial.Setup> actions){
        if(state.get("navigation_version").getAsInt() != 1) throw new IllegalArgumentException("Unsupported navigation snapshot version");
        var route = TutorialNavigation.read(state.getAsJsonArray("navigation"));
        var remainder = state.deepCopy();
        remainder.remove("navigation");
        remainder.remove("navigation_version");
        reset(settings());
        navigation.clear();
        actions.addAll(route);
        if(!remainder.isEmpty()) actions.add(new GuidedTutorial.Setup("_restore_state", "", remainder.toString()));
    }
    private boolean restoreSections(JsonObject state){
        var shown = sandbox();
        boolean sections = state.has("host") || state.has("widgets");
        var host = sections ? state.has("host") ? state.getAsJsonObject("host").deepCopy() : null : state.deepCopy();
        if(host != null) dispatch(() -> GuidedTutorials.host(shown).restoreTutorialState(host));
        if(!closed && sections && state.has("widgets")){
            var widgets = state.getAsJsonObject("widgets").deepCopy();
            var current = sandbox();
            dispatch(() -> TutorialScreenState.restore(current, widgets));
        }
        return !closed;
    }
    public List<String> setupTypes(){
        var res = new ArrayList<>(GENERIC_SETUP);
        if(!live) isolate(sandboxHost()::tutorialSetupTypes).forEach(type -> { if(!res.contains(type)) res.add(type); });
        return List.copyOf(res);
    }
    // Run one setup action; click and type act like player input but never satisfy clicked requirements
    public boolean applySetup(GuidedTutorial.Setup setup){
        if(live || closed) return false;
        switch(setup.type()){
            case "click", "scroll" -> {
                var point = TutorialNavigation.resolve(setup, targets(), width, height);
                if(point == null) return false;
                var shown = sandbox();
                if(setup.type().equals("click")){
                    int button = point.argument().equals("right") ? 1 : point.argument().equals("middle") ? 2 : 0;
                    navigation.record(TutorialNavigation.point("click", targets(), point.x(), point.y(), point.argument(), width, height));
                    dispatch(() -> { shown.mouseClicked(point.x(), point.y(), button); shown.mouseReleased(point.x(), point.y(), button); });
                }else{
                    double amount;
                    try{ amount = point.argument().isBlank() ? -1 : Double.parseDouble(point.argument().strip()); }
                    catch(NumberFormatException err){ return false; }
                    if(!Double.isFinite(amount)) return false;
                    navigation.record(TutorialNavigation.point("scroll", targets(), point.x(), point.y(), String.valueOf(amount), width, height));
                    dispatch(() -> { shown.mouseMoved(point.x(), point.y()); shown.mouseScrolled(point.x(), point.y(), 0, amount); });
                }
                return !closed;
            }
            case "type" -> {
                var shown = sandbox();
                navigation.record(setup);
                dispatch(() -> setup.value().chars().forEach(ch -> shown.charTyped((char)ch, 0)));
                return !closed;
            }
            case "key" -> {
                int key, scan = 0, modifiers = 0;
                try{
                    key = Integer.parseInt(setup.target());
                    if(!setup.value().isBlank()){
                        var parts = setup.value().split(":", -1);
                        if(parts.length == 2){ scan = Integer.parseInt(parts[0]); modifiers = Integer.parseInt(parts[1]); }
                        else modifiers = Integer.parseInt(setup.value());
                    }
                }catch(NumberFormatException err){ return false; }
                if(key < 0 || modifiers < 0 || modifiers > 63) return false;
                var shown = sandbox();
                int code = scan, flags = modifiers;
                navigation.record(setup);
                dispatch(() -> {
                    TutorialKeys.withModifiers(flags, () -> shown.keyPressed(key, code, flags));
                    int released = new TutorialKeys.Chord(key, flags).modifiers();
                    TutorialKeys.withModifiers(released, () -> shown.keyReleased(key, code, released));
                });
                return !closed;
            }
            case "_restore_state" -> {
                return restoreSections(com.google.gson.JsonParser.parseString(setup.value()).getAsJsonObject());
            }
            // Hand a schematic to the renderer the setup names: the screen's own, or a provider's
            case "schematic" -> {
                var schematicId = net.minecraft.resources.ResourceLocation.tryParse(setup.target().strip());
                var schematic = com.rieno.gadgetsandgizmos.lib.tutorial.TutorialData.clientSchematic(net.minecraft.resources.ResourceLocation.tryParse(setup.target().strip()));
                if(schematic == null){
                    com.mojang.logging.LogUtils.getLogger().warn("Tutorial schematic {} is not loaded; a datapack provides it as data/{}/{}/{}.nbt",
                            setup.target(), schematicId == null ? "<namespace>" : schematicId.getNamespace(), com.rieno.gadgetsandgizmos.lib.tutorial.TutorialData.SCHEMATIC_FOLDER,
                            schematicId == null ? "<path>" : schematicId.getPath());
                    return false;
                }
                var shown = sandbox();
                String renderer = setup.value().strip();
                return isolate(() -> {
                    var host = GuidedTutorials.host(shown);
                    if(host != null && offers(host.tutorialSchematicRenderers(), renderer)) return host.applyTutorialSchematic(schematic, renderer);
                    for(var provider : TutorialSchematicProviders.providers(shown))
                        if(offers(provider.renderers(shown), renderer)) return provider.apply(shown, schematic, renderer);
                    return false;
                }) && !closed;
            }
            default -> {
                return isolate(() -> sandboxHost().applyTutorialSetup(setup));
            }
        }
    }
    // Everything on the shown screen that can render a schematic: the screen's own renderers, then providers'
    public List<TutorialChoice> schematicRenderers(){
        if(live || closed) return List.of();
        var shown = sandbox();
        return isolate(() -> {
            var res = new ArrayList<TutorialChoice>();
            var host = GuidedTutorials.host(shown);
            if(host != null) res.addAll(host.tutorialSchematicRenderers());
            for(var provider : TutorialSchematicProviders.providers(shown)) res.addAll(provider.renderers(shown));
            return List.copyOf(res);
        });
    }
    // A blank renderer means the first one offered
    private static boolean offers(List<TutorialChoice> renderers, String renderer){
        return renderer.isEmpty() ? !renderers.isEmpty() : renderers.stream().anyMatch(choice -> choice.value().equals(renderer));
    }

    // Place demo content on the shown screen; returns how many entries could not be placed
    // Demo content only goes into a sandbox; a live view-only screen is never changed
    public int applyDemo(JsonObject demo){
        if(closed || live || demo == null) return 0;
        var shown = sandbox();
        var copy = demo.deepCopy();
        return isolate(() -> TutorialDemo.apply(shown, copy));
    }
    public JsonObject captureDemo(boolean includePlayer){ return TutorialDemo.capture(sandbox(), includePlayer); }
    public List<String> demoKeys(){ return isolate(() -> TutorialDemo.keys(sandbox())); }

    // Authoring dropdown values: "target", "slot", "item", "text_widget", "setup_target", "setup_value",
    // "action_target", "action_value" or "demo" (with the demo key as type)
    public List<TutorialChoice> choices(String field, String type){ return choices(field, type, ""); }
    // Target is the value already chosen for the paired target field, so value lists can follow it
    public List<TutorialChoice> choices(String field, String type, String target){
        var res = new ArrayList<TutorialChoice>();
        var shown = sandbox();
        switch(field){
            case "target" -> targets().keySet().stream().filter(TutorialRenderTargets::preferred).forEach(id -> res.add(TutorialChoice.of(id)));
            case "slot" -> res.addAll(TutorialDemo.slotChoices(shown));
            case "item" -> res.addAll(TutorialDemo.itemChoices());
            case "text_widget" -> textWidgets(res);
            case "setup_target" -> {
                if(type.equals("key")){
                    res.add(new TutorialChoice("258", "Tab")); res.add(new TutorialChoice("257", "Enter"));
                    res.add(new TutorialChoice("256", "Escape")); res.add(new TutorialChoice("259", "Backspace"));
                    res.add(new TutorialChoice("261", "Delete"));
                }
                if(type.equals("click") || type.equals("scroll")) targets().keySet().stream().filter(TutorialRenderTargets::preferred).forEach(id -> res.add(TutorialChoice.of(id)));
                if(type.equals("schematic")) com.rieno.gadgetsandgizmos.lib.tutorial.TutorialData.clientSchematics().forEach((id, schematic) -> res.add(new TutorialChoice(id.toString(),
                        id + " (" + schematic.describe() + ")")));
            }
            case "setup_value" -> {
                if(type.equals("click")){ res.add(new TutorialChoice("", "Left button")); res.add(new TutorialChoice("right", "Right button")); }
                if(type.equals("scroll")) for(int amount : new int[]{-1, -3, -5, -10, 1, 3, 5, 10})
                    res.add(new TutorialChoice(String.valueOf(amount), (amount < 0 ? "Down " : "Up ") + Math.abs(amount) + (Math.abs(amount) == 1 ? " notch" : " notches")));
                if(type.equals("schematic")) res.addAll(schematicRenderers());
                if(type.equals("key")) res.add(new TutorialChoice("", "No modifiers"));
            }
            case "action_target" -> {
                if(type.equals("keys_pressed")) res.addAll(TutorialKeys.modifierChoices());
                if(TutorialScreenConditions.TYPES.contains(type)) res.addAll(TutorialScreenConditions.choices(shown, sandboxHost(), targets(), type));
                else if(type.equals("clicked")) targets().keySet().stream().filter(TutorialRenderTargets::preferred).forEach(id -> res.add(TutorialChoice.of(id)));
                else if(type.startsWith("text_")) textWidgets(res);
                else if(type.equals("slot_contains")) TutorialDemo.slotChoices(shown).forEach(choice ->
                        res.add(new TutorialChoice("slot/" + choice.value(), choice.label(), choice.icon())));
                else if(type.equals("count")) counters().forEach(choice -> {
                    int now = count(choice.value());
                    res.add(new TutorialChoice(choice.value(), choice.label() + (now >= 0 ? " (now " + now + ")" : ""), choice.icon()));
                });
            }
            case "action_value" -> {
                if(type.equals("keys_pressed")) res.addAll(TutorialKeys.keyChoices());
                if(type.equals("state_equals")){
                    var property = TutorialScreenProperties.inspect(shown).get(target);
                    if(property != null) property.options().forEach(value -> res.add(TutorialChoice.of(value)));
                }
                if(type.equals("slot_contains")){
                    res.add(new TutorialChoice("", "Any item"));
                    res.addAll(TutorialDemo.itemChoices());
                }
                if(type.equals("count")){
                    res.add(new TutorialChoice("", "At least 1"));
                    for(int amount : new int[]{2, 3, 5, 10}) res.add(new TutorialChoice(String.valueOf(amount), "At least " + amount));
                    res.add(new TutorialChoice("=0", "Exactly 0 (empty)"));
                    res.add(new TutorialChoice("<=1", "At most 1"));
                }
            }
            case "demo" -> res.addAll(isolate(() -> TutorialDemo.choices(shown, type)));
            default -> {}
        }
        String context = target == null ? "" : target.strip();
        if(!field.equals("demo")) res.addAll(isolate(() -> GuidedTutorials.host(shown).tutorialChoices(field, type, context)));
        var seen = new LinkedHashSet<String>();
        return res.stream().filter(choice -> seen.add(choice.value())).toList();
    }
    // What an action ("action") or setup ("setup") type expects in its target and value fields
    public String help(String field, String type){
        String generic = switch(field + ":" + type){
            case "action:keys_pressed" -> "Modifiers: None, Ctrl, Shift, Alt, Super or a combination. Key: a keyboard key or mouse button, such as Left click or Right click. Mouse presses count inside the allowed interaction area. Completes on a player press during this step; setup replay and keys already held from an earlier step do not count. Extra modifiers must match the selection.";
            case "action:clicked" -> "Passes once the player clicks the target.";
            case "action:text_equals" -> "Target: a text field. Value: the exact text it must contain.";
            case "action:text_contains" -> "Target: a text field. Value: text that must appear in it.";
            case "action:slot_contains" -> "Target: a slot. Value: an item, a #tag or blank for any item; add *4 for a minimum count.";
            case "action:count" -> "Target: a counter the screen offers, such as groups or assigned blocks. Value: a minimum (blank = 1), or =N, >N, <N, <=N.";
            case "setup:click" -> "Clicks the centre of the target. Value: blank for left click, right for right click.";
            case "setup:type" -> "Types the value into whichever field has focus.";
            case "setup:key" -> "Target: a GLFW key code. Value: a modifier mask, or blank for none. Captured navigation also retains handled key presses.";
            case "setup:scroll" -> "Scrolls over the target. Value: wheel notches, negative scrolls down.";
            case "setup:schematic" -> "Target: a schematic from data/<namespace>/guided_tutorial_schematics/<name>.nbt. Value: the GUI that renders it, or blank for the first.";
            default -> field.equals("action") ? TutorialScreenConditions.help(type) : "";
        };
        if(type.equals("schematic")){
            String extra = isolate(() -> sandboxHost().tutorialHelp(field, type));
            return extra.isEmpty() ? generic : generic + " " + extra;
        }
        if(!generic.isEmpty()) return generic;
        return isolate(() -> sandboxHost().tutorialHelp(field, type));
    }
    private void textWidgets(List<TutorialChoice> res){
        TutorialTargets.widgets(sandbox()).forEach((id, widget) -> {
            if(widget instanceof net.minecraft.client.gui.components.EditBox || widget instanceof net.minecraft.client.gui.components.MultiLineEditBox)
                res.add(TutorialChoice.of(id));
        });
        var shown = sandbox();
        var host = GuidedTutorials.host(shown);
        if(host != null) isolate(host::tutorialTextFields).keySet().forEach(id -> res.add(TutorialChoice.of(id)));
    }
    // A discovered text widget's value, or a text field the screen draws itself, such as one inside a modal
    public String textOf(String target){
        String text = TutorialTargets.text(sandbox(), target);
        if(text != null) return text;
        var shown = sandbox();
        var host = GuidedTutorials.host(shown);
        return host == null ? null : isolate(() -> host.tutorialTextFields().get(target));
    }

    // Restore state and demo content now; setup clicks run after rendering discovers their targets.
    // The return value counts immediate failures; preparationFailures() also includes later setup failures.
    public int prepare(GuidedTutorial.Step step){
        clearKeyPresses();
        cancelPreparation();
        var actions = new ArrayList<GuidedTutorial.Setup>();
        if(step.state() != null){
            try{
                if(step.state().has("navigation_version")) appendNavigation(step.state(), actions);
                else if(!restoreSections(step.state())) preparationFailures++;
            }catch(RuntimeException err){
                LogUtils.getLogger().warn("Could not prepare tutorial navigation", err);
                preparationFailures++;
                return preparationFailures;
            }
        }
        preparationFailures += applyDemo(step.demo());
        actions.addAll(step.setup());
        if(!live) setupQueue.begin(actions);
        else preparationFailures += actions.size();
        setupRenderPending = !live && (step.state() != null || step.demo() != null);
        return preparationFailures;
    }
    public boolean preparing(){ return setupQueue.pending() || setupRenderPending; }
    public int preparationFailures(){ return preparationFailures + setupQueue.failed(); }
    public void cancelPreparation(){ setupQueue.clear(); setupRenderPending = false; preparationFailures = 0; }

    private void advanceSetup(){
        var setup = setupQueue.current();
        if(setup == null) return;
        setupQueue.advance(net.minecraft.Util.getMillis(), action -> {
            if(!action.type().equals("click") && !action.type().equals("scroll")) return true;
            return TutorialNavigation.resolve(action, targets(), width, height) != null;
        }, action -> {
            setupRenderPending = true;
            try{ return applySetup(action); }
            catch(RuntimeException err){ LogUtils.getLogger().warn("Tutorial setup {} failed", action, err); return false; }
        });
        if(setupQueue.failed() > 0) LogUtils.getLogger().warn("Tutorial setup stopped at {}: target unavailable or action failed", setup);
    }

    // Restore the original screen and resume its normal subscriptions
    public void close(){
        finish(TutorialLayer.Reason.RESTORED);
    }

    // Get the screen drawn for a possibly wrapped current screen
    public static Screen visible(Screen screen){
        if(screen instanceof TutorialSandboxScreen sandbox && !sandbox.closed) return sandbox.sandbox();
        for(var resolver : VISIBLE_RESOLVERS){
            var shown = resolver.apply(screen);
            if(shown != null && shown != screen) return shown;
        }
        return screen;
    }
    private static final List<java.util.function.UnaryOperator<Screen>> VISIBLE_RESOLVERS = new java.util.concurrent.CopyOnWriteArrayList<>();
    // Let another tutorial runtime report the screen its own wrapper shows, so visible() sees through it too
    public static void addVisibleResolver(java.util.function.UnaryOperator<Screen> resolver){ VISIBLE_RESOLVERS.add(resolver); }

    // Route a screen change requested inside the sandbox; returns false when no sandbox is dispatching
    public static boolean redirect(Screen next){
        var screen = dispatching;
        if(screen == null || screen.closed) return false;
        screen.navigate(next);
        return true;
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        SCREEN
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    @Override protected void init(){ if(stack.isEmpty()) build(); }
    @Override public void resize(Minecraft minecraft, int width, int height){
        renderedScreen = null;
        renderedTargets = TutorialRenderTargets.Recording.EMPTY;
        super.resize(minecraft, width, height);
        if(!live) for(var screen : List.copyOf(stack)) isolate(() -> screen.resize(minecraft, width, height));
        layer.resized();
    }
    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta){
        boolean hover = layer.accepts(mouseX, mouseY);
        int sx = hover ? mouseX : -10000, sy = hover ? mouseY : -10000;
        try{
            var shown = sandbox();
            renderedTargets = TutorialRenderTargets.capture(graphics, width, height, () -> isolate(() -> shown.renderWithTooltip(graphics, sx, sy, delta)));
            renderedScreen = shown;
            setupRenderPending = false;
        }catch(RuntimeException err){ fail(err); return; }
        graphics.flush();
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, LAYER_DEPTH);
        try{ layer.render(graphics, mouseX, mouseY, delta); }
        catch(RuntimeException err){ graphics.pose().popPose(); fail(err); return; }
        graphics.flush();
        graphics.pose().popPose();
        try{ advanceSetup(); }
        catch(RuntimeException err){ fail(err); }
    }
    @Override public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float delta){}
    @Override public boolean mouseClicked(double x, double y, int button){
        pointerForwarded = false;
        boolean consumed = layer.mouseClicked(x, y, button);
        boolean accepted = !consumed && !live && !preparing() && layer.accepts(x, y);
        if(!TutorialIsolation.active()) keyPresses.press(TutorialKeys.mouseButtonCode(button), TutorialKeys.currentModifiers(), accepted);
        if(!accepted) return true;
        var shown = sandbox();
        var targets = targets();
        targets.forEach((id, region) -> { if(region.contains(x, y)) clicked.add(id); });
        pointerForwarded = true;
        navigation.record(TutorialNavigation.point("click", targets, x, y, button == 1 ? "right" : button == 2 ? "middle" : "", width, height));
        dispatch(() -> shown.mouseClicked(x, y, button));
        return true;
    }
    @Override public boolean mouseReleased(double x, double y, int button){
        if(!TutorialIsolation.active()) keyPresses.release(TutorialKeys.mouseButtonCode(button));
        if(layer.mouseReleased(x, y, button)){ pointerForwarded = false; return true; }
        if(pointerForwarded && !live){ var shown = sandbox(); dispatch(() -> shown.mouseReleased(x, y, button)); }
        pointerForwarded = false;
        return true;
    }
    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy){
        if(layer.mouseDragged(x, y, button, dx, dy)) return true;
        if(pointerForwarded && !live){ var shown = sandbox(); dispatch(() -> shown.mouseDragged(x, y, button, dx, dy)); }
        return true;
    }
    @Override public boolean mouseScrolled(double x, double y, double dx, double dy){
        if(layer.mouseScrolled(x, y, dx, dy) || live || preparing() || !layer.accepts(x, y)) return true;
        var shown = sandbox();
        navigation.record(TutorialNavigation.point("scroll", targets(), x, y, String.valueOf(dy), width, height));
        dispatch(() -> shown.mouseScrolled(x, y, dx, dy));
        return true;
    }
    @Override public void mouseMoved(double x, double y){
        if(live || preparing() || !layer.accepts(x, y)) return;
        var shown = sandbox();
        dispatch(() -> shown.mouseMoved(x, y));
    }
    @Override public boolean keyPressed(int key, int scan, int modifiers){
        if(!TutorialIsolation.active()) keyPresses.press(key, modifiers, !preparing());
        if(layer.keyPressed(key, scan, modifiers) || live || preparing() || !layer.acceptsKeys()) return true;
        var shown = sandbox();
        dispatch(() -> {
            if(shown.keyPressed(key, scan, modifiers) && key >= 0)
                navigation.record(new GuidedTutorial.Setup("key", String.valueOf(key), scan + ":" + modifiers));
        });
        return true;
    }
    @Override public boolean keyReleased(int key, int scan, int modifiers){
        if(!TutorialIsolation.active()) keyPresses.release(key);
        if(layer.keyReleased(key, scan, modifiers) || live || preparing() || !layer.acceptsKeys()) return true;
        var shown = sandbox();
        dispatch(() -> shown.keyReleased(key, scan, modifiers));
        return true;
    }
    @Override public boolean charTyped(char ch, int modifiers){
        if(layer.charTyped(ch, modifiers) || live || preparing() || !layer.acceptsKeys()) return true;
        var shown = sandbox();
        dispatch(() -> {
            if(shown.charTyped(ch, modifiers)) navigation.record(new GuidedTutorial.Setup("type", "", String.valueOf(ch)));
        });
        return true;
    }
    @Override public void tick(){
        if(!live){ var shown = sandbox(); dispatch(shown::tick); }
        if(!closed) layer.tick();
    }
    @Override public boolean isPauseScreen(){ return original.isPauseScreen(); }
    @Override public boolean shouldCloseOnEsc(){ return false; }

    // External replacement, death, menu closure and disconnect use the original normal cleanup once
    @Override public void removed(){
        if(closed) return;
        closed = true;
        try{ disposeSandbox(); }
        finally{
            try{ layer.closed(TutorialLayer.Reason.REPLACED); }
            finally{ original.removed(); }
        }
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        HELPERS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    private void build(){
        clearKeyPresses();
        navigation.clear();
        renderedScreen = null;
        renderedTargets = TutorialRenderTargets.Recording.EMPTY;
        clicked.clear();
        Screen created = isolate(() -> host.createTutorialSandbox(settings()));
        if(created == null || created == original){
            live = true;
        }else{
            live = false;
            stack.add(created);
            isolate(() -> created.init(minecraft, width, height));
        }
        // Give the sandbox its own empty inventory before anything can change it, then place the tutorial-wide demo content
        if(!live){
            var menu = TutorialMenus.menu(sandbox());
            if(menu != null){
                TutorialMenus.instance(menu);
                TutorialMenus.activate(menu);
            }
        }
        if(settings.has("demo") && settings.get("demo").isJsonObject()) applyDemo(settings.getAsJsonObject("demo"));
    }

    // Follow sandbox navigation like Minecraft.setScreen, but never close the root instance
    private void navigate(Screen next){
        if(live || stack.isEmpty()) return;
        var top = stack.getLast();
        if(next == top){ isolate(() -> next.init(minecraft, width, height)); return; }
        if(next == null && stack.size() == 1) return;
        isolate(top::removed);
        int idx = next == null ? stack.size() - 2 : stack.indexOf(next);
        if(idx >= 0) while(stack.size() > idx + 1) stack.removeLast();
        else stack.add(next);
        var shown = stack.getLast();
        isolate(() -> shown.init(minecraft, width, height));
    }
    private void disposeSandbox(){
        cancelPreparation();
        if(!live){
            for(var screen : List.copyOf(stack).reversed()){
                try{ isolate(screen::removed); }
                catch(RuntimeException err){ LogUtils.getLogger().error("Could not release tutorial sandbox screen", err); }
            }
        }
        stack.clear();
        live = false;
        TutorialMenus.deactivate();
    }
    private void finish(TutorialLayer.Reason reason){
        if(closed) return;
        closed = true;
        try{ disposeSandbox(); }
        finally{
            try{ layer.closed(reason); }
            finally{
                var mc = Minecraft.getInstance();
                if(mc.screen == this){
                    mc.screen = original;
                    if(original.width != width || original.height != height) original.resize(mc, width, height);
                    host.tutorialResumed();
                }
            }
        }
    }
    private void dispatch(Runnable action){
        try{ isolate(() -> { action.run(); return null; }); }
        catch(RuntimeException err){ fail(err); }
    }
    private void isolate(Runnable action){ isolate(() -> { action.run(); return null; }); }
    private <T> T isolate(Supplier<T> action){
        var prev = dispatching;
        dispatching = this;
        try{ return TutorialIsolation.call(action); }
        finally{ dispatching = prev; }
    }
    private void fail(RuntimeException err){
        LogUtils.getLogger().error("Guided tutorial failed; restoring the original screen", err);
        try{ finish(TutorialLayer.Reason.FAILED); }
        finally{
            SystemToast.add(Minecraft.getInstance().getToasts(), new SystemToast.SystemToastId(5000),
                    Component.literal("Tutorial could not continue"), Component.literal("Your original screen has been restored."));
        }
    }
}
