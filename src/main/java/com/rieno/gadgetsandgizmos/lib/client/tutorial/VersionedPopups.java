package com.rieno.gadgetsandgizmos.lib.client.tutorial;

import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.util.Map;
import java.util.concurrent.ConcurrentSkipListMap;

// Show packaged announcements once per player and exact owning-mod version, before a world is loaded.
public final class VersionedPopups{
    private record Entry(String version, int priority){}
    private static final Map<ResourceLocation, Entry> ENTRIES = new ConcurrentSkipListMap<>();
    private static final java.util.Set<String> SHOWN = new java.util.HashSet<>();
    private static final com.rieno.gadgetsandgizmos.lib.tutorial.VersionedPopupHistory HISTORY =
            new com.rieno.gadgetsandgizmos.lib.tutorial.VersionedPopupHistory(FMLPaths.CONFIGDIR.get().resolve("gadgetsngizmos/versioned_popups.json"));
    private static boolean installed;
    private VersionedPopups(){}

    // The resource is data/<namespace>/<path>; absent files never create a popup or history entry.
    public static void register(ResourceLocation resource, String version){
        register(resource, version, 0);
    }
    public static synchronized void register(ResourceLocation resource, String version, int priority){
        if(version == null || version.isBlank()) throw new IllegalArgumentException("A popup needs a mod version");
        if(ENTRIES.putIfAbsent(resource, new Entry(version, priority)) != null) throw new IllegalArgumentException("Duplicate popup: " + resource);
        if(installed) return;
        installed = true;
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> showPending());
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, (ScreenEvent.KeyPressed.Pre event) -> {
            if(event.getKeyCode() != GLFW.GLFW_KEY_F8 || !Screen.hasControlDown() || !Screen.hasShiftDown()
                    || Minecraft.getInstance().level != null || !TutorialPopups.isMenu(event.getScreen())) return;
            event.setCanceled(true);
            try{ resetAll(); }
            catch(IOException ex){ LogUtils.getLogger().warn("Could not reset update popups", ex); }
        });
    }

    // Reset only this player's current registered version, leaving other players, versions and tutorials unchanged.
    public static boolean reset(ResourceLocation resource) throws IOException{
        var mc = Minecraft.getInstance();
        if(!TutorialPopups.isMenu(mc.screen) || mc.level != null) throw new IllegalStateException("Reset update popups from the main menu");
        var entry = ENTRIES.get(resource);
        if(entry == null) return false;
        String player = mc.getUser().getProfileId().toString(), revision = player + "/" + entry.version();
        HISTORY.forget(player, resource, entry.version());
        TutorialPopups.cancel(resource, revision);
        SHOWN.remove(player + "/" + resource + "/" + entry.version());
        return true;
    }
    public static void resetAll() throws IOException{
        for(var resource : ENTRIES.keySet()) reset(resource);
    }

    private static void showPending(){
        var mc = Minecraft.getInstance();
        if(!TutorialPopups.isMenu(mc.screen) || mc.getOverlay() != null || mc.level != null) return;
        for(var entry : ENTRIES.entrySet()){
            var id = entry.getKey();
            String player = mc.getUser().getProfileId().toString(), version = entry.getValue().version();
            String key = player + "/" + id + "/" + version;
            if(SHOWN.contains(key)) continue;
            SHOWN.add(key);
            try{
                var mod = ModList.get().getModFileById(id.getNamespace());
                if(mod == null) continue;
                var path = mod.getFile().findResource("data", id.getNamespace(), id.getPath());
                if(!Files.isRegularFile(path)) continue;
                if(HISTORY.seen(player, id, version)) continue;
                if(Files.size(path) > 262144) throw new IOException("Popup exceeds 256 KiB");
                var data = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
                String title = data.get("title").getAsString();
                var lines = data.getAsJsonArray("body");
                String body = String.join("\n", lines.asList().stream().map(line -> line.getAsString()).toList());
                String button = data.has("button") ? data.get("button").getAsString() : "Continue";
                TutorialPopups.enqueue(id, player + "/" + version, entry.getValue().priority(),
                        parent -> new TutorialNoticeScreen(parent, title, body, button, () -> acknowledge(player, id, version)));
            }catch(IOException | RuntimeException ex){ LogUtils.getLogger().warn("Could not load popup {}", id, ex); }
        }
    }

    private static void acknowledge(String player, ResourceLocation resource, String version){
        try{
            HISTORY.acknowledge(player, resource, version);
        }catch(IOException | RuntimeException ex){ LogUtils.getLogger().warn("Could not save popup acknowledgement", ex); }
    }
}
