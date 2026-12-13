package com.rieno.gadgetsandgizmos.lib.script;

import java.io.IOException;
import java.util.List;
import java.util.function.Consumer;

// Publish file mutations as small path events without scanning or copying the volume
public final class ScriptObservedStorage implements ScriptFileStorage{
    public record Change(String path, String destination){}
    private final ScriptFileStorage storage;
    private final Consumer<Change> changed;
    public ScriptObservedStorage(ScriptFileStorage storage, Consumer<Change> changed){ this.storage = storage; this.changed = changed; }
    @Override public <T> T access(String path, Operation<T> operation) throws IOException{ return storage.access(path, operation); }
    @Override public Location location(String path) throws IOException{ return storage.location(path); }
    @Override public java.util.Optional<java.nio.file.Path> localPath(String path) throws IOException{ return storage.localPath(path); }
    @Override public boolean exists(String path) throws IOException{ return storage.exists(path); }
    @Override public boolean directory(String path) throws IOException{ return storage.directory(path); }
    @Override public boolean readOnly(String path) throws IOException{ return storage.readOnly(path); }
    @Override public List<Entry> list(String path) throws IOException{ return storage.list(path); }
    @Override public byte[] read(String path) throws IOException{ return storage.read(path); }
    @Override public void write(String path, byte[] data) throws IOException{ storage.write(path, data); changed.accept(new Change(path, "")); }
    @Override public void mkdir(String path) throws IOException{ storage.mkdir(path); changed.accept(new Change(path, "")); }
    @Override public void delete(String path) throws IOException{ storage.delete(path); changed.accept(new Change(path, "")); }
    @Override public void move(String path, String dest) throws IOException{ storage.move(path, dest); changed.accept(new Change(path, dest)); }
}
