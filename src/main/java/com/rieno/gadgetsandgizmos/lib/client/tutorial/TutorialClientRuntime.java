package com.rieno.gadgetsandgizmos.lib.client.tutorial;

import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialRuntime;
import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialRuntimeBridge;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import java.util.function.Function;

// Preserve native screen contracts when the selected implementation lives in the other runtime namespace.
public final class TutorialClientRuntime{
    private static boolean linked;
    private static final ThreadLocal<Boolean> RESOLVING = new ThreadLocal<>();
    private TutorialClientRuntime(){}

    public static TutorialHost foreignHost(Screen screen){
        if(Boolean.TRUE.equals(RESOLVING.get())) return null;
        RESOLVING.set(true);
        String other = TutorialRuntime.SELF.equals(TutorialRuntime.LIBRARY) ? TutorialRuntime.STANDALONE : TutorialRuntime.LIBRARY;
        try{
            var api = Class.forName(TutorialRuntime.type(other, "client.TutorialHost"), false, TutorialClientRuntime.class.getClassLoader());
            if(api.isInstance(screen)) return (TutorialHost)TutorialRuntimeBridge.host(screen, other, TutorialRuntime.SELF);
            var entries = Class.forName(TutorialRuntime.type(other, "client.GuidedTutorials"), false, TutorialClientRuntime.class.getClassLoader());
            var lookup = java.util.Arrays.stream(entries.getMethods()).filter(method -> method.getName().equals("registeredHost") && method.getParameterCount() == 1).findFirst().orElse(null);
            return lookup == null ? null : (TutorialHost)TutorialRuntimeBridge.host(lookup.invoke(null, screen), other, TutorialRuntime.SELF);
        }catch(ClassNotFoundException ignored){ return null; }
        catch(ReflectiveOperationException err){ throw new IllegalStateException("Cannot resolve a compatible tutorial host", err); }
        finally{ RESOLVING.remove(); }
    }
    public static Screen foreignVisible(Screen screen){
        String other = TutorialRuntime.SELF.equals(TutorialRuntime.LIBRARY) ? TutorialRuntime.STANDALONE : TutorialRuntime.LIBRARY;
        if(screen == null || !TutorialRuntime.present(other)) return screen;
        try{
            var type = Class.forName(TutorialRuntime.type(other, "client.TutorialSandboxScreen"));
            if(!type.isInstance(screen) || (Boolean)type.getMethod("closed").invoke(screen)) return screen;
            return (Screen)type.getMethod("sandbox").invoke(screen);
        }catch(ReflectiveOperationException err){ throw new IllegalStateException("Cannot resolve the other tutorial sandbox", err); }
    }
    public static synchronized void link(){
        if(linked) return;
        linked = true;
        String other = TutorialRuntime.SELF.equals(TutorialRuntime.LIBRARY) ? TutorialRuntime.STANDALONE : TutorialRuntime.LIBRARY;
        if(TutorialRuntime.present(other)){
            TutorialSandboxScreen.addVisibleResolver(TutorialClientRuntime::foreignVisible);
            TutorialRuntimeBridge.call(other, "client.TutorialSandboxScreen", "addVisibleResolver", (java.util.function.UnaryOperator<Screen>)(screen ->
                    screen instanceof TutorialSandboxScreen sandbox && !sandbox.closed() ? sandbox.sandbox() : screen));
        }
        if(TutorialRuntime.SELF.equals(TutorialRuntime.STANDALONE) && TutorialRuntime.present(TutorialRuntime.LIBRARY))
            TutorialRuntimeBridge.call(TutorialRuntime.LIBRARY, "network.PayloadTransferChannel", "addSendGuard",
                    (java.util.function.BooleanSupplier)com.rieno.gadgetsandgizmos.lib.tutorial.TutorialIsolation::localActive);
        if(TutorialRuntime.active()){
            if(TutorialRuntime.active(TutorialRuntime.STANDALONE) && TutorialRuntime.present(TutorialRuntime.LIBRARY)) linkCatalog();
            return;
        }
        String winner = TutorialRuntime.owner().id();
        TutorialRuntimeBridge.call(winner, "client.GuidedTutorials", "register", ResourceLocation.fromNamespaceAndPath(TutorialRuntime.SELF, "runtime_hosts"),
                (Function<Screen, Object>)(screen -> TutorialRuntimeBridge.host(GuidedTutorials.registeredHost(screen), TutorialRuntime.SELF, winner)));
    }
    private static void linkCatalog(){
        try{
            var api = Class.forName(TutorialRuntime.type(TutorialRuntime.LIBRARY, "client.TutorialCatalog$Provider"));
            var alias = java.lang.reflect.Proxy.newProxyInstance(api.getClassLoader(), new Class<?>[]{api}, (proxy, method, args) -> {
                if(method.getName().equals("entries")) return TutorialRuntimeBridge.convert(GuidedTutorials.catalog((Screen)args[0]), TutorialRuntime.LIBRARY);
                if(method.getName().equals("start")) return GuidedTutorials.launch((Screen)args[0], (ResourceLocation)args[1]);
                return method.getName().equals("toString") ? "Selected tutorial catalog" : null;
            });
            TutorialRuntimeBridge.call(TutorialRuntime.LIBRARY, "client.TutorialCatalog", "setProvider", alias);
        }catch(ReflectiveOperationException err){ throw new IllegalStateException("Cannot link the legacy tutorial catalog API", err); }
    }
    public static Object history(String method, Object... args){
        if(method.equals("ready")) try{
            Class.forName(TutorialRuntime.type(TutorialRuntime.owner().id(), "client.TutorialHistory")).getMethod("ready");
        }catch(ReflectiveOperationException ignored){ return true; }
        return TutorialRuntimeBridge.call("client.TutorialHistory", method, args);
    }
}
