package com.rieno.gadgetsandgizmos.lib.graph;

import com.rieno.gadgetsandgizmos.lib.script.ScriptFileStorage;
import com.rieno.gadgetsandgizmos.lib.script.ScriptFiles;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

// Store host-defined functions and their complete dependency closure on any portable file storage.
public final class PortableFunctionLibrary{
    public record Definition(String id, String name, CompoundTag data, Set<String> dependencies){
        public Definition{
            if(id == null || id.isBlank() || name == null || name.isBlank()) throw new IllegalArgumentException("A function needs an id and name");
            data = data.copy(); dependencies = Set.copyOf(dependencies);
        }
        @Override public CompoundTag data(){ return data.copy(); }
    }
    public record Bundle(String root, List<Definition> definitions, CompoundTag context){
        public Bundle{
            definitions = List.copyOf(definitions); context = context.copy();
            if(definitions.isEmpty() || definitions.size() > 256 || definitions.stream().noneMatch(val -> val.id().equals(root)))
                throw new IllegalArgumentException("Invalid function bundle");
            var ids = new java.util.HashSet<String>();
            for(var definition : definitions) if(!ids.add(definition.id())) throw new IllegalArgumentException("Duplicate function id");
            for(var definition : definitions) if(!ids.containsAll(definition.dependencies())) throw new IllegalArgumentException("Missing function dependency");
        }
        @Override public CompoundTag context(){ return context.copy(); }
        public Definition entry(){ return definitions.stream().filter(val -> val.id().equals(root)).findFirst().orElseThrow(); }
        public CompoundTag toTag(){
            var tag = new CompoundTag(); tag.putInt("Format", 1); tag.putString("Root", root); tag.put("Context", context.copy());
            var entries = new ListTag();
            for(var definition : definitions){
                var item = new CompoundTag(); item.putString("Id", definition.id()); item.putString("Name", definition.name()); item.put("Data", definition.data());
                var dependencies = new ListTag(); definition.dependencies().stream().sorted().forEach(id -> dependencies.add(net.minecraft.nbt.StringTag.valueOf(id)));
                item.put("Dependencies", dependencies); entries.add(item);
            }
            tag.put("Definitions", entries); return tag;
        }
        public static Bundle fromTag(CompoundTag tag){
            if(tag.getInt("Format") != 1) throw new IllegalArgumentException("Unsupported function bundle");
            var definitions = new java.util.ArrayList<Definition>();
            for(var value : tag.getList("Definitions", Tag.TAG_COMPOUND)){
                var item = (CompoundTag)value; var dependencies = new java.util.LinkedHashSet<String>();
                item.getList("Dependencies", Tag.TAG_STRING).forEach(id -> dependencies.add(id.getAsString()));
                definitions.add(new Definition(item.getString("Id"), item.getString("Name"), item.getCompound("Data"), dependencies));
            }
            return new Bundle(tag.getString("Root"), definitions, tag.getCompound("Context"));
        }
    }
    public record Stored(String path, Bundle bundle){}
    private static final long MAX_EXPANDED_BYTES = 8L * 1024 * 1024;
    private PortableFunctionLibrary(){}

    public static Bundle capture(String root, Function<String, Definition> resolve, CompoundTag context){
        Map<String, Definition> found = new LinkedHashMap<>();
        var pending = new java.util.ArrayDeque<String>(); pending.add(root);
        while(!pending.isEmpty()){
            String id = pending.removeFirst();
            if(found.containsKey(id)) continue;
            if(found.size() >= 256) throw new IllegalArgumentException("Too many function dependencies");
            var definition = resolve.apply(id);
            if(definition == null || !id.equals(definition.id())) throw new IllegalArgumentException("Missing function dependency: " + id);
            found.put(id, definition); definition.dependencies().stream().sorted().forEach(pending::addLast);
        }
        return new Bundle(root, List.copyOf(found.values()), context);
    }

    // Each save creates a new file, preserving existing copies and provider capacity checks.
    public static String save(ScriptFileStorage storage, String directory, Bundle bundle) throws IOException{
        directory = ScriptFiles.path(directory);
        var output = new ByteArrayOutputStream(); NbtIo.writeCompressed(bundle.toTag(), output);
        byte[] bytes = output.toByteArray();
        if(bytes.length > ScriptFiles.MAX_FILE_BYTES) throw new IOException("Function bundle exceeds 1 MiB");
        decode(bytes);
        if(!storage.exists(directory)) storage.mkdir(directory);
        String path = ScriptFiles.child(directory, UUID.randomUUID() + ".nbt");
        storage.write(path, bytes); return path;
    }
    public static Bundle read(ScriptFileStorage storage, String path) throws IOException{
        byte[] bytes = storage.read(ScriptFiles.path(path));
        if(bytes.length > ScriptFiles.MAX_FILE_BYTES) throw new IOException("Function bundle exceeds 1 MiB");
        return decode(bytes);
    }
    private static Bundle decode(byte[] bytes) throws IOException{
        try{ return Bundle.fromTag(NbtIo.readCompressed(new ByteArrayInputStream(bytes), NbtAccounter.create(MAX_EXPANDED_BYTES))); }
        catch(RuntimeException ex){ throw new IOException("Invalid or oversized function bundle", ex); }
    }
    public static List<Stored> catalog(ScriptFileStorage storage, String directory) throws IOException{
        if(!storage.exists(directory)) return List.of();
        var result = new java.util.ArrayList<Stored>();
        for(var entry : storage.list(directory)){
            if(entry.directory() || !entry.name().endsWith(".nbt")) continue;
            String path = ScriptFiles.child(directory, entry.name());
            try{ result.add(new Stored(path, read(storage, path))); }
            catch(IOException | RuntimeException ignored){}
            if(result.size() == 128) break;
        }
        return List.copyOf(result);
    }
}
