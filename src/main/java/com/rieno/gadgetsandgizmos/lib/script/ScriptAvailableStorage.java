package com.rieno.gadgetsandgizmos.lib.script;

import java.io.IOException;
import java.util.List;
import java.util.function.BooleanSupplier;

// Invalidate open files as soon as their physical medium or controller connection disappears
public final class ScriptAvailableStorage implements ScriptFileStorage{
    private final ScriptFileStorage storage;
    private final BooleanSupplier available;
    public ScriptAvailableStorage(ScriptFileStorage storage, BooleanSupplier available){ this.storage = storage; this.available = available; }
    private void check() throws IOException{ if(!available.getAsBoolean()) throw new IOException("The media is no longer connected"); }
    @Override public <T> T access(String path, Operation<T> operation) throws IOException{ check(); return storage.access(path, operation); }
    @Override public java.util.Optional<java.nio.file.Path> localPath(String path) throws IOException{ check(); return storage.localPath(path); }
    @Override public Location location(String path) throws IOException{ check(); return storage.location(path); }
    @Override public boolean exists(String path) throws IOException{ check(); return storage.exists(path); }
    @Override public boolean directory(String path) throws IOException{ check(); return storage.directory(path); }
    @Override public boolean readOnly(String path) throws IOException{ check(); return storage.readOnly(path); }
    @Override public List<Entry> list(String path) throws IOException{ check(); return storage.list(path); }
    @Override public byte[] read(String path) throws IOException{ check(); return storage.read(path); }
    @Override public void write(String path, byte[] data) throws IOException{ check(); storage.write(path, data); }
    @Override public void mkdir(String path) throws IOException{ check(); storage.mkdir(path); }
    @Override public void delete(String path) throws IOException{ check(); storage.delete(path); }
    @Override public void move(String path, String dest) throws IOException{ check(); storage.move(path, dest); }
}
