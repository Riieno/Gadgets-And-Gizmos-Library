package com.rieno.gadgetsandgizmos.lib.client.tutorial;

import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialData;
import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialHistoryStore;
import net.minecraft.resources.ResourceLocation;
import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialRuntime;
import net.neoforged.fml.loading.FMLPaths;

// Remember completed and skipped tutorials for the connected player and world
public final class TutorialHistory{
    private static final TutorialHistoryStore STORE = new TutorialHistoryStore(
            FMLPaths.CONFIGDIR.get().resolve("gadgetsngizmos").resolve("guided_tutorials.json"));
    private TutorialHistory(){}

    public static boolean ready(){ if(!TutorialRuntime.active()) return (Boolean)TutorialClientRuntime.history("ready"); return TutorialData.clientHistoryScope() != null; }
    public static boolean autoStart(){ if(!TutorialRuntime.active()) return (Boolean)TutorialClientRuntime.history("autoStart"); return STORE.autoStart(); }
    public static void autoStart(boolean val){ if(!TutorialRuntime.active()){ TutorialClientRuntime.history("autoStart", val); return; } STORE.autoStart(val); }
    public static boolean seen(ResourceLocation id, int revision){ if(!TutorialRuntime.active()) return (Boolean)TutorialClientRuntime.history("seen", id, revision); return STORE.seen(TutorialData.clientHistoryScope(), id, revision); }
    public static String state(ResourceLocation id){ if(!TutorialRuntime.active()) return (String)TutorialClientRuntime.history("state", id); return STORE.state(TutorialData.clientHistoryScope(), id); }
    public static void complete(ResourceLocation id, int revision){ if(!TutorialRuntime.active()){ TutorialClientRuntime.history("complete", id, revision); return; } STORE.complete(TutorialData.clientHistoryScope(), id, revision); }
    public static void skip(ResourceLocation id, int revision){ if(!TutorialRuntime.active()){ TutorialClientRuntime.history("skip", id, revision); return; } STORE.skip(TutorialData.clientHistoryScope(), id, revision); }
    public static void forget(ResourceLocation id){ if(!TutorialRuntime.active()){ TutorialClientRuntime.history("forget", id); return; } STORE.forget(TutorialData.clientHistoryScope(), id); }
    public static void forgetAll(){ if(!TutorialRuntime.active()){ TutorialClientRuntime.history("forgetAll"); return; } STORE.forgetAll(TutorialData.clientHistoryScope()); }
}
