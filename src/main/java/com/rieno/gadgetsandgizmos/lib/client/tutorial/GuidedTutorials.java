package com.rieno.gadgetsandgizmos.lib.client.tutorial;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import com.rieno.gadgetsandgizmos.lib.tutorial.GuidedTutorial;
import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialRuntime;
import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialRuntimeBridge;
import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialData;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

// First-open tutorials start automatically on matching screens; the replay key restarts them on demand.
public final class GuidedTutorials{
    private static final Map<ResourceLocation, Function<Screen, TutorialHost>> ADAPTERS = new LinkedHashMap<>();
    private static final KeyMapping REPLAY = new KeyMapping("key.gadgetsngizmos.tutorial", GLFW.GLFW_KEY_F8, "key.categories.misc");
    private GuidedTutorials(){}

    public static void register(ResourceLocation id, Function<Screen, TutorialHost> adapter){
        if(ADAPTERS.putIfAbsent(id, adapter) != null) throw new IllegalArgumentException("Duplicate tutorial adapter: " + id);
        if(!TutorialRuntime.active()) TutorialRuntimeBridge.forwardAdapter(id, adapter, TutorialRuntime.SELF);
    }
    public static void bootstrap(IEventBus bus){
        TutorialClientRuntime.link();
        if(!TutorialRuntime.active()) return;
        bus.addListener((RegisterKeyMappingsEvent evt) -> evt.register(REPLAY));
        // A server command reset this player's history; tutorials start again on their next open
        TutorialData.onClientReset(id -> {
            if(id == null) TutorialHistory.forgetAll(); else TutorialHistory.forget(id);
            var mc = net.minecraft.client.Minecraft.getInstance();
            net.minecraft.client.gui.components.toasts.SystemToast.add(mc.getToasts(), new net.minecraft.client.gui.components.toasts.SystemToast.SystemToastId(3000),
                    net.minecraft.network.chat.Component.literal("Guided tutorials reset"),
                    net.minecraft.network.chat.Component.literal(id == null ? "First-open tutorials will start again." : id + " will start again."));
        });
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, (ScreenEvent.KeyPressed.Pre evt) -> {
            if(TutorialPopups.isMenu(evt.getScreen()) && Screen.hasControlDown() && Screen.hasShiftDown()) return;
            if(!(evt.getScreen() instanceof TutorialSandboxScreen) && REPLAY.matches(evt.getKeyCode(), evt.getScanCode())){
                if(replay(evt.getScreen())) evt.setCanceled(true);
            }
        });
        // Claim matching library tutorials before an older embedded runtime can launch the same generic screen.
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, (ClientTickEvent.Post evt) -> autoStart());
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut evt) -> TutorialData.clearClient());
    }

    // Resolve an explicit host without creating a generic fallback, for integrations with another tutorial runtime.
    public static TutorialHost registeredHost(Screen screen){
        if(screen instanceof TutorialHost host) return host;
        for(var adapter : ADAPTERS.values()){
            TutorialHost host = adapter.apply(screen);
            if(host != null) return host;
        }
        return TutorialClientRuntime.foreignHost(screen);
    }

    // Adapters cover screens that cannot implement the host contract; other screens get a view-only host
    public static TutorialHost host(Screen screen){
        var host = registeredHost(screen);
        if(host != null) return host;
        // Any registered container screen gets an interactive sandbox sharing its protected menu
        if(screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> container){
            return new TutorialHost(){
                @Override public ResourceLocation tutorialScreenId(){ return genericScreenId(screen); }
                @Override public ResourceLocation tutorialBlockId(){ return containerBlockId(); }
                @Override public Screen createTutorialSandbox(JsonObject settings){ return TutorialMenus.copy(container); }
            };
        }
        return () -> genericScreenId(screen);
    }
    // Block under the crosshair, so container tutorials can target one block's GUI
    private static ResourceLocation containerBlockId(){
        var mc = Minecraft.getInstance();
        if(mc.level == null || !(mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit) || hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) return null;
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(hit.getBlockPos()).getBlock());
    }
    public static ResourceLocation genericScreenId(Screen screen){
        return ResourceLocation.fromNamespaceAndPath("gadgetsngizmos",
                "screen/" + screen.getClass().getName().replace('.', '/').replace('$', '/').toLowerCase(Locale.ROOT));
    }

    // Matching tutorials, highest priority first
    public static Map<ResourceLocation, GuidedTutorial> tutorials(TutorialHost host){
        var screenId = host.tutorialScreenId();
        var blockId = host.tutorialBlockId();
        var found = new LinkedHashMap<ResourceLocation, GuidedTutorial>();
        TutorialData.clientTutorials().entrySet().stream()
                .filter(entry -> entry.getValue().screen().equals(screenId) && (entry.getValue().block() == null || entry.getValue().block().equals(blockId)))
                .sorted(Comparator.<Map.Entry<ResourceLocation, GuidedTutorial>>comparingInt(entry -> -entry.getValue().priority())
                        .thenComparing(Map.Entry::getKey))
                .forEach(entry -> found.put(entry.getKey(), entry.getValue()));
        return found;
    }
    // Entry points are where a player starts: only they start on first open. A tutorial another tutorial offers as a follow-up
    // is not one unless it sets "entry": true, so follow-ups only play when the player chooses them
    public static boolean entryPoint(ResourceLocation id, GuidedTutorial tutorial){
        if(tutorial.entry() != null) return tutorial.entry();
        return TutorialData.clientTutorials().values().stream()
                .noneMatch(other -> other != tutorial && other.next().stream().anyMatch(next -> next.id().equals(id)));
    }

    // Whether every config condition of a step matches this game, so the step is shown
    public static boolean shows(GuidedTutorial.Step step){
        return step.when().stream().allMatch(cond -> com.rieno.gadgetsandgizmos.lib.config.ConfigOptions.matches(cond.mod(), cond.type(), cond.path(), cond.value()));
    }
    // Whether a tutorial has any step to show with this game's config
    public static boolean available(GuidedTutorial tutorial){ return tutorial.steps().stream().anyMatch(GuidedTutorials::shows); }

    // The next first-open entry point this player has not completed or skipped at its current revision
    public static Map.Entry<ResourceLocation, GuidedTutorial> pending(TutorialHost host){
        for(var entry : tutorials(host).entrySet()){
            if(entry.getValue().firstOpen() && entryPoint(entry.getKey(), entry.getValue()) && available(entry.getValue())
                    && !TutorialHistory.seen(entry.getKey(), entry.getValue().revision())) return entry;
        }
        return null;
    }

    // Whether a host can present a tutorial in its sandbox
    public static boolean presents(TutorialHost host, GuidedTutorial tutorial){
        return host != null && host.tutorialScreenIds().contains(tutorial.screen())
                && (tutorial.block() == null || tutorial.block().equals(host.tutorialBlockId()));
    }
    // Whether launch can play a tutorial from this screen, itself or through a registered launcher
    public static boolean launchable(Screen origin, GuidedTutorial tutorial){
        if(origin instanceof TutorialNoticeScreen || TutorialPopups.busy()) return false;
        if(!TutorialRuntime.active()) return (Boolean)TutorialRuntimeBridge.call("client.GuidedTutorials", "launchable", origin, tutorial);
        if(origin == null || origin instanceof TutorialSandboxScreen || !available(tutorial)) return false;
        return presents(host(origin), tutorial) || TutorialLaunchers.find(tutorial) != null;
    }
    // Every tutorial with a step to show, ordered by screen, priority and title, with its state, shown step count and whether
    // it can start from origin
    public static java.util.List<TutorialCatalog.Entry> catalog(Screen origin){
        if(!TutorialRuntime.active()) return (java.util.List<TutorialCatalog.Entry>)TutorialRuntimeBridge.local(TutorialRuntimeBridge.call("client.GuidedTutorials", "catalog", origin));
        var res = new java.util.ArrayList<TutorialCatalog.Entry>();
        TutorialData.clientTutorials().entrySet().stream()
                .sorted(Comparator.<Map.Entry<ResourceLocation, GuidedTutorial>, String>comparing(entry -> entry.getValue().screen().toString())
                        .thenComparingInt(entry -> -entry.getValue().priority()).thenComparing(entry -> entry.getValue().title()))
                .filter(entry -> available(entry.getValue()))
                .forEach(entry -> {
                    var data = entry.getValue();
                    String state = TutorialHistory.state(entry.getKey());
                    if(!TutorialHistory.seen(entry.getKey(), data.revision())) state = state.isEmpty() ? "new" : "updated";
                    int shown = (int)data.steps().stream().filter(GuidedTutorials::shows).count();
                    res.add(new TutorialCatalog.Entry(entry.getKey(), data.title(), data.screen(), data.block(), shown, state,
                            launchable(origin, data), data.next().stream().map(GuidedTutorial.Next::id).toList(), entryPoint(entry.getKey(), data)));
                });
        return java.util.List.copyOf(res);
    }
    // Follow-ups of a tutorial that can start from origin, in authored order
    public static java.util.List<Map.Entry<GuidedTutorial.Next, GuidedTutorial>> followUps(Screen origin, GuidedTutorial tutorial){
        var res = new java.util.ArrayList<Map.Entry<GuidedTutorial.Next, GuidedTutorial>>();
        for(var next : tutorial.next()){
            var data = TutorialData.clientTutorials().get(next.id());
            if(data != null && launchable(origin, data)) res.add(Map.entry(next, data));
        }
        return res;
    }
    // Start a tutorial from a list: on the origin's own sandbox when it presents the tutorial's screen, otherwise on a launched
    // copy of the tutorial's GUI. Either way the origin is restored when the tutorial ends.
    public static boolean launch(Screen origin, ResourceLocation id){
        if(origin instanceof TutorialNoticeScreen || TutorialPopups.busy()) return false;
        if(!TutorialRuntime.active()) return (Boolean)TutorialRuntimeBridge.call("client.GuidedTutorials", "launch", origin, id);
        var data = TutorialData.clientTutorials().get(id);
        if(data == null || !launchable(origin, data) || Minecraft.getInstance().screen != origin) return false;
        var settings = data.sandbox();
        if(!settings.has("tutorial_screen")) settings.addProperty("tutorial_screen", data.screen().toString());
        var player = new TutorialPlayer(id, data, new HistoryListener());
        var host = host(origin);
        if(presents(host, data)) return new TutorialSandboxScreen(origin, host, settings, player).open();
        var launcher = TutorialLaunchers.find(data);
        TutorialHost launched = new TutorialHost(){
            @Override public ResourceLocation tutorialScreenId(){ return data.screen(); }
            @Override public ResourceLocation tutorialBlockId(){ return data.block(); }
            @Override public Screen createTutorialSandbox(JsonObject sandboxSettings){ return launcher.create(data, sandboxSettings); }
        };
        return new TutorialSandboxScreen(origin, launched, settings, player).open();
    }

    public static boolean start(Screen original, ResourceLocation id){
        if(original instanceof TutorialNoticeScreen || TutorialPopups.busy()) return false;
        if(!TutorialRuntime.active()) return (Boolean)TutorialRuntimeBridge.call("client.GuidedTutorials", "start", original, id);
        var data = TutorialData.clientTutorials().get(id);
        return data != null && start(original, id, data, new HistoryListener());
    }
    // Play any tutorial, including unsaved authoring previews, on a fresh sandbox of the current screen
    public static boolean start(Screen original, ResourceLocation id, GuidedTutorial tutorial, TutorialPlayer.Listener listener){
        if(original == null || original instanceof TutorialSandboxScreen || !available(tutorial)) return false;
        var screen = sandbox(original, tutorial.sandbox(), new TutorialPlayer(id, tutorial, listener));
        return screen != null;
    }
    // Open a sandbox of the current screen under any layer
    public static TutorialSandboxScreen sandbox(Screen original, JsonObject settings, TutorialLayer layer){
        if(original == null || original instanceof TutorialSandboxScreen || original instanceof TutorialNoticeScreen
                || TutorialPopups.busy() || Minecraft.getInstance().screen != original) return null;
        var screen = new TutorialSandboxScreen(original, host(original), settings, layer);
        return screen.open() ? screen : null;
    }

    // Replay the pending tutorial, otherwise the highest priority tutorial for this screen
    public static boolean replay(Screen screen){
        if(!TutorialRuntime.active()) return (Boolean)TutorialRuntimeBridge.call("client.GuidedTutorials", "replay", screen);
        if(screen == null || screen instanceof TutorialSandboxScreen) return false;
        var host = host(screen);
        var pending = pending(host);
        if(pending != null) return start(screen, pending.getKey());
        var all = tutorials(host).entrySet().stream().filter(entry -> available(entry.getValue())).toList();
        if(all.isEmpty()) return false;
        var first = all.stream().filter(entry -> entryPoint(entry.getKey(), entry.getValue())).findFirst().orElse(all.getFirst());
        return start(screen, first.getKey());
    }

    private static void autoStart(){
        var mc = Minecraft.getInstance();
        var screen = mc.screen;
        if(screen == null || screen instanceof TutorialSandboxScreen || screen instanceof TutorialNoticeScreen
                || TutorialPopups.busy() || mc.player == null || mc.getOverlay() != null) return;
        if(!TutorialHistory.ready() || TutorialData.clientTutorials().isEmpty() || !TutorialHistory.autoStart()) return;
        try{
            var pending = pending(host(screen));
            if(pending != null && !start(screen, pending.getKey())) TutorialHistory.skip(pending.getKey(), pending.getValue().revision());
        }catch(RuntimeException err){ LogUtils.getLogger().error("Could not start guided tutorial", err); }
    }

    // Completed and skipped lessons do not start again until their revision increases
    private static final class HistoryListener implements TutorialPlayer.Listener{
        @Override public void finished(TutorialPlayer player, boolean completed){
            if(completed) TutorialHistory.complete(player.id(), player.tutorial().revision());
            else TutorialHistory.skip(player.id(), player.tutorial().revision());
            var screen = Minecraft.getInstance().screen;
            if(screen instanceof TutorialSandboxScreen sandbox && sandbox.layer() == player) sandbox.close();
        }
        @Override public void interrupted(TutorialPlayer player, boolean failed){
            if(failed) TutorialHistory.skip(player.id(), player.tutorial().revision());
        }
        // Record the completion, return to the origin, then start the chosen follow-up from there
        @Override public void continueWith(TutorialPlayer player, ResourceLocation next){
            var mc = Minecraft.getInstance();
            Screen origin = mc.screen instanceof TutorialSandboxScreen sandbox && sandbox.layer() == player ? sandbox.original() : null;
            finished(player, true);
            if(origin != null) mc.tell(() -> { if(mc.screen == origin) launch(origin, next); });
        }
    }
}
