package com.rieno.gadgetsandgizmos.lib.script;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BiFunction;

// Run browser previews against isolated snapshots with bounded player-owned lifetimes
public final class ScriptFilePreviews{
    private static final Map<ServerPlayer, Preview> PREVIEWS = new WeakHashMap<>();
    private static boolean installed;
    private ScriptFilePreviews(){}
    private static final class Preview{
        final BlockEntity owner;
        final Object menu;
        final String root, path, token;
        final ScriptSession session;
        int expires = 20;
        String error = "";
        Preview(BlockEntity owner, ServerPlayer player, CompoundTag request, ScriptSession session){
            this.owner = owner; menu = player.containerMenu; root = request.getString("Root"); path = request.getString("Path");
            token = request.getString("PreviewId"); this.session = session;
        }
    }
    public static void close(ServerPlayer player, String token){
        var preview = PREVIEWS.get(player);
        if(preview != null && preview.token.equals(token)){ PREVIEWS.remove(player); preview.session.close(); }
    }
    public static CompoundTag handle(BlockEntity owner, ServerPlayer player, CompoundTag request, Map<String, ScriptFileService.Root> roots,
            BiFunction<UUID, ScriptFileStorage, ScriptSession> factory) throws IOException{
        install();
        String action = request.getString("Action"); var result = request.copy(); result.putBoolean("Success", true);
        if(action.equals("preview_close")){ close(player, request.getString("PreviewId")); return result; }
        var volume = roots.get(request.getString("Root"));
        if(volume == null) throw new IOException("Storage is no longer available");
        String path = ScriptFiles.path(request.getString("Path"));
        if(action.equals("preview")){
            var previous = PREVIEWS.remove(player); if(previous != null) previous.session.close();
            String source = request.contains("Draft") ? request.getString("Draft") : ScriptFileService.text(volume.storage(), path);
            if(source.length() + 14 > LuaScripts.MAX_SOURCE_LENGTH) throw new IOException("The script is too large to preview");
            var snapshot = new ScriptMemoryStorage(ScriptFiles.MAX_COPY_BYTES + 1024 * 1024);
            ScriptFiles.snapshot(volume.storage(), snapshot, Set.of());
            UUID id = UUID.randomUUID();
            ScriptSession session = factory.apply(id, snapshot);
            var preview = new Preview(owner, player, request, session);
            try{ session.submit(new ScriptRequest(id, 1, "term.attach()\n" + source, Map.of(), Map.of())); }
            catch(RuntimeException ex){ session.close(); throw ex; }
            PREVIEWS.put(player, preview);
        }
        var preview = PREVIEWS.get(player);
        if(preview == null || preview.owner != owner || preview.menu != player.containerMenu || !preview.root.equals(request.getString("Root"))
                || !preview.path.equals(path) || !preview.token.equals(request.getString("PreviewId"))) throw new IOException("Choose a file to load in the preview");
        preview.expires = 20;
        if(action.equals("preview_input")) preview.session.input(new ScriptInput(request.getString("Input"), request.getDouble("X"), request.getDouble("Y"), request.getInt("Value"), request.getString("Text")));
        var terminal = preview.session.terminal(); if(terminal != null) result.put("Terminal", terminal.displayFrame());
        result.putString("Error", preview.error); return result;
    }
    private static void install(){
        if(installed) return;
        installed = true;
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> PREVIEWS.entrySet().removeIf(entry -> {
            var player = entry.getKey(); var preview = entry.getValue();
            if(player.getServer() != event.getServer()) return false;
            if(player.hasDisconnected() || preview.owner.isRemoved() || player.containerMenu != preview.menu || --preview.expires <= 0){ preview.session.close(); return true; }
            preview.session.tick();
            for(var response = preview.session.poll(); response != null; response = preview.session.poll()) if(!response.valid()) preview.error = response.error();
            return false;
        }));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> PREVIEWS.entrySet().removeIf(entry -> {
            if(entry.getKey().getServer() != event.getServer()) return false;
            entry.getValue().session.close(); return true;
        }));
    }
}
