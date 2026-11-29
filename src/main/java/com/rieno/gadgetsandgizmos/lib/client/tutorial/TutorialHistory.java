package com.rieno.gadgetsandgizmos.lib.client.tutorial;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.loading.FMLPaths;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

// Remember completed and skipped tutorials per client so first-open lessons only start once per revision.
public final class TutorialHistory{
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static JsonObject data;
    private TutorialHistory(){}

    public static boolean autoStart(){ return !load().has("auto_start") || load().get("auto_start").getAsBoolean(); }
    public static void autoStart(boolean val){ load().addProperty("auto_start", val); save(); }

    // A newer tutorial revision starts again on its next screen visit
    public static boolean seen(ResourceLocation id, int revision){
        var entry = tutorials().getAsJsonObject(id.toString());
        return entry != null && entry.has("revision") && entry.get("revision").getAsInt() >= revision;
    }
    public static String state(ResourceLocation id){
        var entry = tutorials().getAsJsonObject(id.toString());
        return entry == null || !entry.has("state") ? "" : entry.get("state").getAsString();
    }
    public static void complete(ResourceLocation id, int revision){ record(id, revision, "completed"); }
    public static void skip(ResourceLocation id, int revision){ record(id, revision, "skipped"); }
    public static void forget(ResourceLocation id){ tutorials().remove(id.toString()); save(); }
    public static void forgetAll(){ load().add("tutorials", new JsonObject()); save(); }

    private static void record(ResourceLocation id, int revision, String state){
        var entry = new JsonObject();
        entry.addProperty("state", state); entry.addProperty("revision", revision);
        tutorials().add(id.toString(), entry);
        save();
    }
    private static JsonObject tutorials(){
        var root = load();
        if(!root.has("tutorials") || !root.get("tutorials").isJsonObject()) root.add("tutorials", new JsonObject());
        return root.getAsJsonObject("tutorials");
    }
    private static Path file(){ return FMLPaths.CONFIGDIR.get().resolve("gadgetsngizmos").resolve("guided_tutorials.json"); }
    private static JsonObject load(){
        if(data != null) return data;
        data = new JsonObject();
        Path path = file();
        if(Files.isRegularFile(path)){
            try{
                var parsed = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8));
                if(parsed.isJsonObject()) data = parsed.getAsJsonObject();
            }catch(IOException | RuntimeException err){ LogUtils.getLogger().warn("Could not read guided tutorial history", err); }
        }
        return data;
    }
    private static void save(){
        Path path = file();
        try{
            Files.createDirectories(path.getParent());
            Path temp = Files.createTempFile(path.getParent(), "guided_tutorials", ".tmp");
            Files.writeString(temp, JSON.toJson(load()), StandardCharsets.UTF_8);
            Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        }catch(IOException err){ LogUtils.getLogger().warn("Could not save guided tutorial history", err); }
    }
}
