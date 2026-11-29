package com.rieno.gadgetsandgizmos.lib.tutorial;
import net.minecraft.resources.ResourceLocation;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
// Export a new standalone datapack without overwriting another mod's files.
public final class TutorialExports{
    private TutorialExports(){}
    public static Path exportPack(Path directory, ResourceLocation id, GuidedTutorial tutorial) throws IOException{
        return exportPack(directory, id, tutorial, Map.of());
    }
    // Also write the given schematic files into the pack at data/<namespace>/guided_tutorial_schematics/<path>.nbt
    public static Path exportPack(Path directory, ResourceLocation id, GuidedTutorial tutorial, Map<ResourceLocation, byte[]> schematics) throws IOException{
        Objects.requireNonNull(id, "id");
        if(id.getPath().contains("..")) throw new IllegalArgumentException("Export path cannot contain '..'");
        var valid = GuidedTutorial.fromJson(tutorial.toJson());
        Path parent = directory.toAbsolutePath().normalize();
        Path root = parent.resolve("tutorial-" + java.util.UUID.randomUUID()).normalize();
        Path file = root.resolve("data").resolve(id.getNamespace()).resolve("guided_tutorials").resolve(id.getPath() + ".json").normalize();
        if(!file.startsWith(root) || !root.startsWith(parent)) throw new IllegalArgumentException("Export must remain inside its pack");
        Files.createDirectories(file.getParent());
        Files.writeString(file, valid.toJson(), StandardOpenOption.CREATE_NEW);
        Files.writeString(root.resolve("pack.mcmeta"), "{\"pack\":{\"pack_format\":48,\"description\":\"Guided tutorial export\"}}", StandardOpenOption.CREATE_NEW);
        for(var entry : schematics.entrySet()) write(schematicFile(root.resolve("data"), entry.getKey()), entry.getValue());
        return file;
    }

    // Schematic ids a tutorial's steps load through "schematic" setup actions
    public static Set<ResourceLocation> schematicIds(GuidedTutorial tutorial){
        var res = new LinkedHashSet<ResourceLocation>();
        for(var step : tutorial.steps()) for(var setup : step.setup()){
            var id = setup.type().equals("schematic") ? ResourceLocation.tryParse(setup.target().strip()) : null;
            if(id != null) res.add(id);
        }
        return res;
    }

    // Write schematics for a tutorial exported to a chosen file. Inside a datapack (data/<ns>/guided_tutorials/...) they go to
    // data/<id namespace>/guided_tutorial_schematics/; anywhere else to the same data/<namespace>/guided_tutorial_schematics/ layout
    // beside the file, ready to copy into a datapack
    public static List<Path> exportSchematics(Path tutorialFile, Map<ResourceLocation, byte[]> schematics) throws IOException{
        Path target = tutorialFile.toAbsolutePath().normalize();
        Path data = null;
        for(Path dir = target.getParent(); dir != null && dir.getParent() != null && dir.getParent().getParent() != null; dir = dir.getParent()){
            if(dir.getFileName().toString().equals("guided_tutorials") && dir.getParent().getParent().getFileName().toString().equals("data")){
                data = dir.getParent().getParent();
                break;
            }
        }
        var written = new java.util.ArrayList<Path>();
        for(var entry : schematics.entrySet()){
            Path file = schematicFile(data != null ? data : target.getParent().resolve("data"), entry.getKey());
            write(file, entry.getValue());
            written.add(file);
        }
        return written;
    }

    // data/<namespace>/guided_tutorial_schematics/<path>.nbt under a datapack's data folder
    public static Path schematicFile(Path data, ResourceLocation id){
        return inside(data.resolve(id.getNamespace()).resolve(TutorialData.SCHEMATIC_FOLDER), "", id.getPath());
    }
    private static Path inside(Path folder, String namespace, String path){
        if(path.contains("..")) throw new IllegalArgumentException("Schematic path cannot contain '..'");
        Path root = folder.toAbsolutePath().normalize();
        Path file = (namespace.isEmpty() ? root : root.resolve(namespace)).resolve(path + ".nbt").normalize();
        if(!file.startsWith(root)) throw new IllegalArgumentException("Schematic must remain inside its folder");
        return file;
    }
    private static void write(Path file, byte[] bytes) throws IOException{
        Files.createDirectories(file.getParent());
        Files.write(file, bytes);
    }
    // Write validated tutorial JSON to a file the player chose, replacing it when it already exists
    public static Path exportFile(Path file, GuidedTutorial tutorial) throws IOException{
        var valid = GuidedTutorial.fromJson(tutorial.toJson());
        Path target = file.toAbsolutePath().normalize();
        if(target.getParent() != null) Files.createDirectories(target.getParent());
        Files.writeString(target, valid.toJson());
        return target;
    }
}
