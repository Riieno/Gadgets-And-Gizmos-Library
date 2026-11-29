package com.rieno.gadgetsandgizmos.lib.script;

import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// Hold an isolated writable snapshot for previews without changing the source disk
public final class ScriptMemoryStorage implements ScriptFileStorage, ScriptStorageCapacity{
    private final Map<String, byte[]> files = new HashMap<>();
    private final Set<String> directories = new HashSet<>(Set.of(""));
    private final long capacity;
    public ScriptMemoryStorage(long capacity){ this.capacity = capacity; }
    @Override public long capacity(){ return capacity; }
    @Override public synchronized long used(){ return files.values().stream().mapToLong(data -> data.length).sum(); }
    @Override public synchronized boolean exists(String path){ return files.containsKey(ScriptFiles.path(path)) || directories.contains(path); }
    @Override public synchronized boolean directory(String path){ return directories.contains(ScriptFiles.path(path)); }
    @Override public boolean readOnly(String path){ ScriptFiles.path(path); return false; }
    @Override public synchronized List<Entry> list(String path) throws IOException{
        if(!directory(path)) throw new IOException("Directory is unavailable");
        return java.util.stream.Stream.concat(files.keySet().stream(), directories.stream()).filter(name -> !name.equals(path)
                && ScriptFiles.parent(name).equals(path)).distinct().sorted().map(name -> new Entry(ScriptFiles.name(name), directory(name), false)).toList();
    }
    @Override public synchronized byte[] read(String path) throws IOException{
        byte[] data = files.get(ScriptFiles.path(path)); if(data == null) throw new IOException("File is unavailable"); return data.clone();
    }
    @Override public synchronized void write(String path, byte[] data) throws IOException{
        ScriptFiles.writable(this, path);
        if(directory(path) || !directory(ScriptFiles.parent(path))) throw new IOException("The parent directory is unavailable");
        if(data.length > ScriptFiles.MAX_FILE_BYTES || used() - files.getOrDefault(path, new byte[0]).length + data.length > capacity) throw new IOException("Disk is full");
        files.put(path, data.clone());
    }
    @Override public synchronized void mkdir(String path) throws IOException{
        ScriptFiles.writable(this, path);
        String next = "";
        for(String part : path.split("/")){
            next = ScriptFiles.child(next, part); if(files.containsKey(next)) throw new IOException("A file occupies the directory"); directories.add(next);
        }
    }
    @Override public synchronized void delete(String path) throws IOException{
        ScriptFiles.writable(this, path);
        files.keySet().removeIf(name -> name.equals(path) || name.startsWith(path + "/"));
        directories.removeIf(name -> name.equals(path) || name.startsWith(path + "/"));
    }
    @Override public synchronized void move(String path, String dest) throws IOException{
        ScriptFiles.copy(this, path, this, dest, true);
    }
}
