package com.rieno.gadgetsandgizmos.lib.tutorial;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

// Keep popup acknowledgements independent of world-specific tutorial progress and numeric tutorial revisions.
public final class VersionedPopupHistory{
    private final Path file;
    public VersionedPopupHistory(Path file){ this.file = file.toAbsolutePath(); }
    private String key(String player, ResourceLocation resource, String version){ return player + "/" + resource + "/" + version; }
    private JsonObject load() throws IOException{
        if(!Files.isRegularFile(file)) return new JsonObject();
        try{ return JsonParser.parseString(Files.readString(file)).getAsJsonObject(); }
        catch(RuntimeException ex){ throw new IOException("Invalid popup history", ex); }
    }
    public synchronized boolean seen(String player, ResourceLocation resource, String version) throws IOException{
        return load().has(key(player, resource, version));
    }
    public synchronized void acknowledge(String player, ResourceLocation resource, String version) throws IOException{
        var history = load(); history.addProperty(key(player, resource, version), true);
        save(history);
    }
    public synchronized void forget(String player, ResourceLocation resource, String version) throws IOException{
        var history = load();
        if(history.remove(key(player, resource, version)) != null) save(history);
    }
    private void save(JsonObject history) throws IOException{
        Files.createDirectories(file.getParent());
        var temp = Files.createTempFile(file.getParent(), "popups", ".tmp");
        try{
            Files.writeString(temp, history.toString());
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        }finally{ Files.deleteIfExists(temp); }
    }
}
