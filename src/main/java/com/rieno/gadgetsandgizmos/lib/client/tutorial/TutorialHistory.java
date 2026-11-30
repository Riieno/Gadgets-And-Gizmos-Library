package com.rieno.gadgetsandgizmos.lib.client.tutorial;

import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialData;
import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialHistoryStore;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.loading.FMLPaths;

// Remember completed and skipped tutorials for the connected player and world
public final class TutorialHistory{
    private static final TutorialHistoryStore STORE = new TutorialHistoryStore(
            FMLPaths.CONFIGDIR.get().resolve("gadgetsngizmos").resolve("guided_tutorials.json"));
    private TutorialHistory(){}

    public static boolean ready(){ return TutorialData.clientHistoryScope() != null; }
    public static boolean autoStart(){ return STORE.autoStart(); }
    public static void autoStart(boolean val){ STORE.autoStart(val); }
    public static boolean seen(ResourceLocation id, int revision){ return STORE.seen(TutorialData.clientHistoryScope(), id, revision); }
    public static String state(ResourceLocation id){ return STORE.state(TutorialData.clientHistoryScope(), id); }
    public static void complete(ResourceLocation id, int revision){ STORE.complete(TutorialData.clientHistoryScope(), id, revision); }
    public static void skip(ResourceLocation id, int revision){ STORE.skip(TutorialData.clientHistoryScope(), id, revision); }
    public static void forget(ResourceLocation id){ STORE.forget(TutorialData.clientHistoryScope(), id); }
    public static void forgetAll(){ STORE.forgetAll(TutorialData.clientHistoryScope()); }
}
