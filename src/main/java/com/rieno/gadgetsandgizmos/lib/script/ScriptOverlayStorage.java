package com.rieno.gadgetsandgizmos.lib.script;

import java.io.IOException;
import java.util.List;
import java.util.Set;

// Keep a few host-owned boot files private while all ordinary files use the selected live volume
public final class ScriptOverlayStorage implements ScriptFileStorage{
    private final ScriptFileStorage storage;
    private final ScriptMemoryStorage overlay = new ScriptMemoryStorage(1024 * 1024);
    private final Set<String> names;
    public ScriptOverlayStorage(ScriptFileStorage storage, Set<String> names){ this.storage = storage; this.names = Set.copyOf(names); }
    private ScriptFileStorage resolve(String path){ return names.contains(ScriptFiles.path(path)) ? overlay : storage; }
    @Override public boolean exists(String path) throws IOException{ return resolve(path).exists(path); }
    @Override public boolean directory(String path) throws IOException{ return resolve(path).directory(path); }
    @Override public boolean readOnly(String path) throws IOException{ return resolve(path).readOnly(path); }
    @Override public List<Entry> list(String path) throws IOException{
        if(!path.isEmpty()) return resolve(path).list(path);
        var entries = new java.util.ArrayList<>(storage.list(path)); entries.removeIf(entry -> names.contains(entry.name()));
        overlay.list("").stream().filter(entry -> names.contains(entry.name())).forEach(entries::add);
        return List.copyOf(entries);
    }
    @Override public byte[] read(String path) throws IOException{ return resolve(path).read(path); }
    @Override public void write(String path, byte[] data) throws IOException{ resolve(path).write(path, data); }
    @Override public void mkdir(String path) throws IOException{ resolve(path).mkdir(path); }
    @Override public void delete(String path) throws IOException{ resolve(path).delete(path); }
    @Override public void move(String path, String dest) throws IOException{
        if(resolve(path) != resolve(dest)) throw new IOException("Cannot move a runtime boot file");
        resolve(path).move(path, dest);
    }
}
