package com.rieno.gadgetsandgizmos.lib.script;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import java.io.IOException;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

// Expose a resource-pack directory as a read-only volume, including files supplied by addon mods
public final class ScriptResourceStorage implements ScriptFileStorage{
    private final Map<String, net.minecraft.server.packs.resources.Resource> files;
    public ScriptResourceStorage(ResourceManager resources, ResourceLocation directory){
        String prefix = directory.getPath() + "/";
        var entries = new java.util.LinkedHashMap<String, net.minecraft.server.packs.resources.Resource>();
        resources.listResources(directory.getPath(), id -> id.getNamespace().equals(directory.getNamespace()))
                .forEach((id, resource) -> entries.put(id.getPath().substring(prefix.length()), resource));
        files = Map.copyOf(entries);
    }
    @Override public boolean exists(String path){ return files.containsKey(ScriptFiles.path(path)) || directory(path); }
    @Override public boolean directory(String path){
        path = ScriptFiles.path(path);
        String prefix = path.isEmpty() ? "" : path + "/";
        return path.isEmpty() || files.keySet().stream().anyMatch(name -> name.startsWith(prefix));
    }
    @Override public boolean readOnly(String path){ ScriptFiles.path(path); return true; }
    @Override public List<Entry> list(String path) throws IOException{
        if(!directory(path)) throw new IOException("No such directory");
        String prefix = path.isEmpty() ? "" : ScriptFiles.path(path) + "/";
        return files.keySet().stream().filter(name -> name.startsWith(prefix)).map(name -> name.substring(prefix.length()).split("/")[0])
                .distinct().map(name -> new Entry(name, directory(prefix + name), true, true))
                .sorted(Comparator.comparing(Entry::directory).reversed().thenComparing(Entry::name)).toList();
    }
    @Override public byte[] read(String path) throws IOException{
        var resource = files.get(ScriptFiles.path(path)); if(resource == null) throw new IOException("No such file");
        try(var stream = resource.open()){
            byte[] data = stream.readNBytes(ScriptFiles.MAX_FILE_BYTES + 1);
            if(data.length > ScriptFiles.MAX_FILE_BYTES) throw new IOException("Resource exceeds the file limit");
            return data;
        }
    }
    @Override public void write(String path, byte[] data) throws IOException{ throw readOnly(); }
    @Override public void mkdir(String path) throws IOException{ throw readOnly(); }
    @Override public void delete(String path) throws IOException{ throw readOnly(); }
    @Override public void move(String path, String dest) throws IOException{ throw readOnly(); }
    private IOException readOnly(){ return new IOException("ROM is read only"); }
}
