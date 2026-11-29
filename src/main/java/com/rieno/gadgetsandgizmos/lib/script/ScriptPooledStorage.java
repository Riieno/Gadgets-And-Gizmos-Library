package com.rieno.gadgetsandgizmos.lib.script;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;

// Keep whole files on ordered physical disks while exposing one logical quota and directory tree
public final class ScriptPooledStorage implements ScriptFileStorage, ScriptStorageCapacity{
    private static final Object LOCK = new Object();
    private final List<ScriptFileStorage> disks;
    private final Object lock;
    private final java.util.function.LongSupplier reserved;
    public ScriptPooledStorage(List<ScriptFileStorage> disks) throws IOException{ this(disks, () -> 0L); }

    // Reserved bytes count against the shared quota without occupying any file on the disks
    public ScriptPooledStorage(List<ScriptFileStorage> disks, java.util.function.LongSupplier reserved) throws IOException{
        if(disks.isEmpty()) throw new IllegalArgumentException("A storage pool needs at least one disk");
        this.disks = List.copyOf(disks); lock = LOCK;
        this.reserved = java.util.Objects.requireNonNull(reserved);
    }
    public List<ScriptFileStorage> disks(){ return disks; }
    public java.util.function.LongSupplier reservation(){ return reserved; }
    public long reserved(){ return Math.max(0, reserved.getAsLong()); }
    @Override public long capacity(){
        long total = 0;
        for(var disk : disks) try{ total += ScriptStorageCapacity.of(disk, "").capacity(); }
        catch(IOException ex){ throw new IllegalStateException(ex.getMessage(), ex); }
        return total;
    }
    @Override public long used() throws IOException{ return fileUsed() + reserved(); }

    // Get the bytes held by files on the pooled disks, excluding the reservation
    public long fileUsed() throws IOException{
        synchronized(lock){ long total = 0; for(var disk : disks) total += ScriptStorageCapacity.of(disk, "").used(); return total; }
    }
    @Override public Location location(String path) throws IOException{ check(); return new Location(this, ScriptFiles.path(path)); }
    @Override public <T> T access(String path, Operation<T> operation) throws IOException{ synchronized(lock){ check(); return operation.run(); } }
    private void check() throws IOException{ for(var disk : disks) disk.exists(""); }
    private ScriptFileStorage containing(String path) throws IOException{
        ScriptFiles.path(path); check();
        for(var disk : disks) if(disk.exists(path)) return disk;
        throw new IOException("No such file: " + path);
    }
    @Override public Optional<Path> localPath(String path) throws IOException{
        synchronized(lock){
            if(!ScriptFiles.path(path).isEmpty()) return containing(path).localPath(path);
            check(); List<Path> allocated = new ArrayList<>();
            for(var disk : disks){ var directory = disk.localPath(""); directory.ifPresent(allocated::add); }
            if(allocated.isEmpty()) return Optional.empty();
            return allocated.size() > 1 ? Optional.ofNullable(allocated.getFirst().getParent()) : Optional.of(allocated.getFirst());
        }
    }
    @Override public boolean exists(String path) throws IOException{
        synchronized(lock){ ScriptFiles.path(path); check(); for(var disk : disks) if(disk.exists(path)) return true; return false; }
    }
    @Override public boolean directory(String path) throws IOException{ synchronized(lock){ return containing(path).directory(path); } }
    @Override public boolean readOnly(String path) throws IOException{ synchronized(lock){ check(); return false; } }
    @Override public List<Entry> list(String path) throws IOException{
        synchronized(lock){
            check(); var entries = new LinkedHashMap<String, Entry>();
            for(var disk : disks) if(disk.exists(path) && disk.directory(path)) for(var entry : disk.list(path)) entries.putIfAbsent(entry.name(), entry);
            if(!directory(path)) throw new IOException("Not a directory: " + path);
            var result = new ArrayList<>(entries.values());
            result.sort(Comparator.comparing(Entry::directory).reversed().thenComparing(Entry::name, String.CASE_INSENSITIVE_ORDER));
            return List.copyOf(result);
        }
    }
    @Override public byte[] read(String path) throws IOException{ synchronized(lock){ return containing(path).read(path); } }
    @Override public void write(String path, byte[] data) throws IOException{
        synchronized(lock){
            ScriptFiles.writable(this, path); check();
            if(!directory(ScriptFiles.parent(path))) throw new IOException("The parent directory is unavailable");
            ScriptFileStorage previous = exists(path) ? containing(path) : null;
            long existing = previous != null && !previous.directory(path) ? previous.read(path).length : 0;
            long shared = capacity() - used() + existing;
            if(data.length > shared) throw new ScriptStorageFullException(data.length, shared);
            var ordered = new ArrayList<>(disks);
            if(previous != null){ ordered.remove(previous); ordered.addFirst(previous); }
            long largest = 0;
            for(var disk : ordered){
                long replaced = disk.exists(path) && !disk.directory(path) ? disk.read(path).length : 0;
                var quota = ScriptStorageCapacity.of(disk, "");
                long available = quota.capacity() - quota.used() + replaced;
                largest = Math.max(largest, available);
                if(data.length > available) continue;
                String parent = ScriptFiles.parent(path);
                if(!disk.exists(parent)) disk.mkdir(parent);
                disk.write(path, data);
                if(previous != null && previous != disk) previous.delete(path);
                return;
            }
            throw new ScriptStorageFullException(data.length, largest);
        }
    }
    @Override public void mkdir(String path) throws IOException{
        synchronized(lock){
            ScriptFiles.writable(this, path); check();
            for(var disk : disks) if(ScriptStorageCapacity.of(disk, "").freeSpace() > 0){ disk.mkdir(path); return; }
            throw new ScriptStorageFullException(1, 0);
        }
    }
    @Override public void delete(String path) throws IOException{
        synchronized(lock){ ScriptFiles.writable(this, path); check(); for(var disk : disks) if(disk.exists(path)) disk.delete(path); }
    }
    @Override public void move(String path, String dest) throws IOException{
        synchronized(lock){
            ScriptFiles.writable(this, path); ScriptFiles.writable(this, dest); check();
            if(dest.equals(path) || dest.startsWith(path + "/")) throw new IOException("Cannot move a directory into itself");
            if(exists(dest)) throw new IOException("The destination already exists");
            if(!directory(ScriptFiles.parent(dest))) throw new IOException("The parent directory is unavailable");
            for(var disk : disks) if(disk.exists(path)){
                String parent = ScriptFiles.parent(dest); if(!disk.exists(parent)) disk.mkdir(parent);
                disk.move(path, dest);
            }
        }
    }
}
