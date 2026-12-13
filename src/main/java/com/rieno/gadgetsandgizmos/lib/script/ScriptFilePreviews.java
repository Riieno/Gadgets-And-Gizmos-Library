package com.rieno.gadgetsandgizmos.lib.script;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import java.io.IOException;
import java.util.Map;
import java.util.function.Consumer;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BiFunction;

// Run each browser preview in a dedicated VM and push changed terminal state
public final class ScriptFilePreviews{
    private static final Map<ServerPlayer, Preview> PREVIEWS = new WeakHashMap<>();
    private static boolean installed;
    private ScriptFilePreviews(){}
    private static final class Preview{
        final BlockEntity owner;
        final Object menu;
        final String root, path, token;
        final ScriptSession session;
        final Consumer<CompoundTag> publish;
        final Runnable release;
        ScriptTerminal terminal;
        String error = "", publishedError = "";
        Preview(BlockEntity owner, ServerPlayer player, CompoundTag request, ScriptSession session, Consumer<CompoundTag> publish, Runnable release){
            this.owner = owner; menu = player.containerMenu; root = request.getString("Root"); path = request.getString("Path");
            token = request.getString("PreviewId"); this.session = session; this.publish = publish; this.release = release;
        }
        void close(){ try{ session.close(); }finally{ release.run(); } }
    }
    public static void close(ServerPlayer player, String token){
        var preview = PREVIEWS.get(player);
        if(preview != null && preview.token.equals(token)){ PREVIEWS.remove(player); preview.close(); }
    }
    public static CompoundTag handle(BlockEntity owner, ServerPlayer player, CompoundTag request, Map<String, ScriptFileService.Root> roots,
            BiFunction<UUID, ScriptFileStorage, ScriptSession> factory) throws IOException{
        return handle(owner, player, request, roots, factory, null, () -> {});
    }
    public static CompoundTag handle(BlockEntity owner, ServerPlayer player, CompoundTag request, Map<String, ScriptFileService.Root> roots,
            BiFunction<UUID, ScriptFileStorage, ScriptSession> factory, Consumer<CompoundTag> publish, Runnable release) throws IOException{
        install();
        Consumer<CompoundTag> updates = publish == null ? null : response -> {
            if(player.server.isSameThread()) publish.accept(response);
            else player.server.execute(() -> publish.accept(response));
        };
        String action = request.getString("Action"); var result = request.copy(); result.remove("Draft"); result.putBoolean("Success", true);
        if(action.equals("preview_close")){ close(player, request.getString("PreviewId")); return result; }
        var volume = roots.get(request.getString("Root"));
        if(volume == null) throw new IOException("Storage is no longer available");
        String path = ScriptFiles.path(request.getString("Path"));
        if(action.equals("preview")){
            var previous = PREVIEWS.remove(player); if(previous != null) previous.close();
            String source = request.contains("Draft") ? request.getString("Draft") : ScriptFileService.text(volume.storage(), path);
            UUID id = UUID.randomUUID();
            ScriptFileStorage storage = updates == null ? volume.storage() : new ScriptObservedStorage(volume.storage(), change -> {
                var res = new CompoundTag(); res.putString("Action", "storage_changed"); res.putBoolean("Success", true);
                res.putString("Root", request.getString("Root")); res.putString("Path", change.path());
                res.putString("Destination", change.destination()); updates.accept(res);
            });
            ScriptSession session = factory.apply(id, storage);
            var preview = new Preview(owner, player, request, session, updates, release);
            try{ session.submit(new ScriptRequest(id, 1, ScriptTerminalOs.source(source, path), Map.of(), Map.of())); }
            catch(RuntimeException ex){ preview.close(); throw ex; }
            PREVIEWS.put(player, preview);
        }
        var preview = PREVIEWS.get(player);
        if(preview == null || preview.owner != owner || preview.menu != player.containerMenu || !preview.root.equals(request.getString("Root"))
                || !preview.path.equals(path) || !preview.token.equals(request.getString("PreviewId"))) throw new IOException("Choose a file to load in the preview");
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
            if(player.hasDisconnected() || preview.owner.isRemoved() || player.containerMenu != preview.menu){ preview.close(); return true; }
            preview.session.tick();
            for(var response = preview.session.poll(); response != null; response = preview.session.poll()) if(!response.valid()) preview.error = response.error();
            var terminal = preview.session.terminal();
            if(!java.util.Objects.equals(terminal, preview.terminal) || !preview.error.equals(preview.publishedError)){
                preview.terminal = terminal; preview.publishedError = preview.error;
                if(preview.publish != null){
                    var res = new CompoundTag(); res.putString("Action", "preview_update"); res.putString("Root", preview.root);
                    res.putString("Path", preview.path); res.putString("PreviewId", preview.token); res.putBoolean("Success", true);
                    if(terminal != null) res.put("Terminal", terminal.displayFrame());
                    res.putString("Error", preview.error); preview.publish.accept(res);
                }
            }
            return false;
        }));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> PREVIEWS.entrySet().removeIf(entry -> {
            if(entry.getKey().getServer() != event.getServer()) return false;
            entry.getValue().close(); return true;
        }));
    }
}
