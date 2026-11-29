package com.rieno.gadgetsandgizmos.lib.script;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

// Retain live item labels while forwarding filesystem identity and connection checks
public final class ScriptLabelledStorage implements ScriptFileStorage, ScriptMediaLabel{
    private final ScriptFileStorage storage;
    private final Supplier<String> label;
    private final Consumer<String> rename;
    public ScriptLabelledStorage(ScriptFileStorage storage, Supplier<String> label, Consumer<String> rename){
        this.storage = storage; this.label = label; this.rename = rename;
    }
    @Override public String label() throws IOException{ storage.exists(""); return label.get(); }
    @Override public void label(String value) throws IOException{ storage.exists(""); rename.accept(value); }
    @Override public Location location(String path) throws IOException{ return storage.location(path); }
    @Override public Optional<Path> localPath(String path) throws IOException{ return storage.localPath(path); }
    @Override public <T> T access(String path, Operation<T> operation) throws IOException{ return storage.access(path, operation); }
    @Override public boolean exists(String path) throws IOException{ return storage.exists(path); }
    @Override public boolean directory(String path) throws IOException{ return storage.directory(path); }
    @Override public boolean readOnly(String path) throws IOException{ return storage.readOnly(path); }
    @Override public List<Entry> list(String path) throws IOException{ return storage.list(path); }
    @Override public byte[] read(String path) throws IOException{ return storage.read(path); }
    @Override public void write(String path, byte[] data) throws IOException{ storage.write(path, data); }
    @Override public void mkdir(String path) throws IOException{ storage.mkdir(path); }
    @Override public void delete(String path) throws IOException{ storage.delete(path); }
    @Override public void move(String path, String dest) throws IOException{ storage.move(path, dest); }
}
