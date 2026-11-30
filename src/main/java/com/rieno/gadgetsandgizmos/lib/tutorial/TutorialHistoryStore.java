package com.rieno.gadgetsandgizmos.lib.tutorial;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Objects;
import java.util.UUID;

// Keep tutorial history for each world and player while retaining client preferences
public final class TutorialHistoryStore{
    public record Scope(UUID world, UUID player){
        public Scope{ Objects.requireNonNull(world); Objects.requireNonNull(player); }
    }

    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private final Path file;
    private JsonObject data;

    public TutorialHistoryStore(Path file){ this.file = Objects.requireNonNull(file); }

    public boolean autoStart(){ return !load().has("auto_start") || load().get("auto_start").getAsBoolean(); }
    public void autoStart(boolean val){ load().addProperty("auto_start", val); save(); }

    public boolean seen(Scope scope, ResourceLocation id, int revision){
        var entry = entry(scope, id);
        return entry != null && entry.has("revision") && entry.get("revision").getAsInt() >= revision;
    }
    public String state(Scope scope, ResourceLocation id){
        var entry = entry(scope, id);
        return entry == null || !entry.has("state") ? "" : entry.get("state").getAsString();
    }
    public void complete(Scope scope, ResourceLocation id, int revision){ record(scope, id, revision, "completed"); }
    public void skip(Scope scope, ResourceLocation id, int revision){ record(scope, id, revision, "skipped"); }
    public void forget(Scope scope, ResourceLocation id){
        var tutorials = tutorials(scope, false);
        if(tutorials == null) return;
        tutorials.remove(id.toString()); save();
    }
    public void forgetAll(Scope scope){
        var tutorials = tutorials(scope, false);
        if(tutorials == null) return;
        tutorials.asMap().clear(); save();
    }

    private JsonObject entry(Scope scope, ResourceLocation id){
        var tutorials = tutorials(scope, false);
        if(tutorials == null) return null;
        var entry = tutorials.get(id.toString());
        return entry != null && entry.isJsonObject() ? entry.getAsJsonObject() : null;
    }
    private void record(Scope scope, ResourceLocation id, int revision, String state){
        var tutorials = tutorials(scope, true);
        if(tutorials == null) return;
        var entry = new JsonObject();
        entry.addProperty("state", state); entry.addProperty("revision", revision);
        tutorials.add(id.toString(), entry); save();
    }
    private JsonObject tutorials(Scope scope, boolean create){
        if(scope == null) return null;
        var worlds = object(load(), "worlds", create);
        var world = object(worlds, scope.world().toString(), create);
        var players = object(world, "players", create);
        var player = object(players, scope.player().toString(), create);
        return object(player, "tutorials", create);
    }
    private static JsonObject object(JsonObject parent, String key, boolean create){
        if(parent == null) return null;
        var value = parent.get(key);
        if(value != null && value.isJsonObject()) return value.getAsJsonObject();
        if(!create) return null;
        var result = new JsonObject(); parent.add(key, result); return result;
    }
    private JsonObject load(){
        if(data != null) return data;
        data = new JsonObject();
        if(Files.isRegularFile(file)){
            try{
                var parsed = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
                if(parsed.isJsonObject()) data = parsed.getAsJsonObject();
            }catch(IOException | RuntimeException err){ LogUtils.getLogger().warn("Could not read guided tutorial history", err); }
        }
        return data;
    }
    private void save(){
        Path path = file.toAbsolutePath();
        try{
            Files.createDirectories(path.getParent());
            Path temp = Files.createTempFile(path.getParent(), "guided_tutorials", ".tmp");
            Files.writeString(temp, JSON.toJson(load()), StandardCharsets.UTF_8);
            Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        }catch(IOException err){ LogUtils.getLogger().warn("Could not save guided tutorial history", err); }
    }
}
