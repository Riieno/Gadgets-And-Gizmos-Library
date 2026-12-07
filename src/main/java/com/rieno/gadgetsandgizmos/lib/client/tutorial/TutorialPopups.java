package com.rieno.gadgetsandgizmos.lib.client.tutorial;

import com.mojang.logging.LogUtils;
import com.rieno.gadgetsandgizmos.lib.tutorial.PopupSequence;
import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.lang.reflect.InvocationTargetException;
import java.util.Map;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Predicate;

// One menu-modal coordinator for consumers of the library and compatible standalone tutorial runtimes.
public final class TutorialPopups{
    private static final PopupSequence<Screen> QUEUE = new PopupSequence<>(10);
    private static final Map<ResourceLocation, Predicate<Screen>> MENUS = new ConcurrentSkipListMap<>();
    private static final Map<ResourceLocation, BooleanSupplier> GUARDS = new ConcurrentSkipListMap<>();
    private static boolean installed;
    private TutorialPopups(){}

    // Higher priorities go first, then owning resource id and revision; a visible popup is never preempted.
    public static boolean enqueue(ResourceLocation id, String revision, int priority, Function<Screen, Screen> create){
        var peer = coordinator();
        if(peer != null) return (Boolean)call(peer, "enqueue", new Class<?>[]{ResourceLocation.class, String.class, int.class, Function.class}, id, revision, priority, create);
        bootstrap();
        return QUEUE.enqueue(java.util.Objects.requireNonNull(id) + "@" + java.util.Objects.requireNonNull(revision), priority, create);
    }
    // Custom title-menu implementations can opt in without treating every third-party screen as an idle menu.
    public static void registerMenu(ResourceLocation id, Predicate<Screen> menu){
        var peer = coordinator();
        if(peer != null){ call(peer, "registerMenu", new Class<?>[]{ResourceLocation.class, Predicate.class}, id, menu); return; }
        if(MENUS.putIfAbsent(id, java.util.Objects.requireNonNull(menu)) != null) throw new IllegalArgumentException("Duplicate popup menu: " + id);
    }
    // A mod can reserve the foreground while it is preparing a screen that has not opened yet.
    public static void registerGuard(ResourceLocation id, BooleanSupplier busy){
        var peer = coordinator();
        if(peer != null){ call(peer, "registerGuard", new Class<?>[]{ResourceLocation.class, BooleanSupplier.class}, id, busy); return; }
        if(GUARDS.putIfAbsent(id, java.util.Objects.requireNonNull(busy)) != null) throw new IllegalArgumentException("Duplicate popup guard: " + id);
    }
    public static boolean isMenu(Screen screen){
        var peer = coordinator();
        if(peer != null) return (Boolean)call(peer, "isMenu", new Class<?>[]{Screen.class}, screen);
        return screen != null && !QUEUE.active(screen) && (screen.getClass() == TitleScreen.class || MENUS.values().stream().anyMatch(menu -> menu.test(screen)));
    }
    public static boolean busy(){
        var peer = coordinator();
        if(peer != null) return (Boolean)call(peer, "busy", new Class<?>[0]);
        var mc = Minecraft.getInstance();
        return mc != null && QUEUE.active(mc.screen);
    }
    public static boolean complete(Screen screen){
        var peer = coordinator();
        if(peer != null) return (Boolean)call(peer, "complete", new Class<?>[]{Screen.class}, screen);
        var mc = Minecraft.getInstance();
        return mc != null && mc.screen == screen && QUEUE.complete(screen);
    }
    // Discard a waiting request; a visible modal must finish through its own controls.
    public static boolean cancel(ResourceLocation id, String revision){
        var peer = coordinator();
        if(peer != null) return (Boolean)call(peer, "cancel", new Class<?>[]{ResourceLocation.class, String.class}, id, revision);
        if(busy()) return false;
        return QUEUE.cancel(id + "@" + revision);
    }
    private static synchronized void bootstrap(){
        if(installed) return;
        installed = true;
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (ClientTickEvent.Post event) -> tick());
    }
    private static void tick(){
        var mc = Minecraft.getInstance();
        var current = mc.screen;
        try{
            boolean blocked = mc.getOverlay() != null || mc.level != null || GUARDS.values().stream().anyMatch(BooleanSupplier::getAsBoolean);
            var next = QUEUE.next(current, isMenu(current), blocked);
            if(next != null && mc.screen == current && mc.getOverlay() == null) mc.setScreen(next);
        }catch(RuntimeException ex){ LogUtils.getLogger().warn("Could not present queued tutorial popup", ex); }
    }

    // Shared JDK and Minecraft signatures avoid coupling either runtime to the other's implementation classes.
    // Prefer the library's coordinator independently of tutorial playback version election, falling back for older binaries.
    private static Class<?> coordinator(){
        if(TutorialRuntime.SELF.equals(TutorialRuntime.LIBRARY) || !TutorialRuntime.present(TutorialRuntime.LIBRARY)) return null;
        try{
            var type = Class.forName(TutorialRuntime.type(TutorialRuntime.LIBRARY, "client.TutorialPopups"), false, TutorialPopups.class.getClassLoader());
            type.getMethod("enqueue", ResourceLocation.class, String.class, int.class, Function.class);
            return type;
        }catch(ClassNotFoundException | NoSuchMethodException oldRuntime){ return null; }
    }
    private static Object call(Class<?> type, String method, Class<?>[] types, Object... args){
        try{ return type.getMethod(method, types).invoke(null, args); }
        catch(InvocationTargetException ex){
            if(ex.getCause() instanceof RuntimeException failure) throw failure;
            if(ex.getCause() instanceof Error failure) throw failure;
            throw new IllegalStateException("Popup coordinator failed", ex.getCause());
        }catch(ReflectiveOperationException ex){ throw new IllegalStateException("Cannot share tutorial popup queue", ex); }
    }
}
