package com.rieno.gadgetsandgizmos.lib.compat.computercraft;

import com.rieno.gadgetsandgizmos.lib.script.ScriptDirectoryStorage;
import dan200.computercraft.api.filesystem.WritableMount;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.OpenOption;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

// Expose the same portable disk to CC drives, committing writes before reporting success
public final class PortableMediaMount implements WritableMount, com.rieno.gadgetsandgizmos.lib.script.ScriptFileStorageProvider{
    private final com.rieno.gadgetsandgizmos.lib.script.ScriptFileStorage storage;
    private final com.rieno.gadgetsandgizmos.lib.script.ScriptStorageCapacity capacity;
    public PortableMediaMount(ScriptDirectoryStorage storage){ this(storage, storage); }
    public PortableMediaMount(com.rieno.gadgetsandgizmos.lib.script.ScriptFileStorage storage,
            com.rieno.gadgetsandgizmos.lib.script.ScriptStorageCapacity capacity){ this.storage = storage; this.capacity = capacity; }
    @Override public com.rieno.gadgetsandgizmos.lib.script.ScriptFileStorage fileStorage(){ return storage; }
    public static List<Object> signature(com.rieno.gadgetsandgizmos.lib.script.ScriptFileStorage storage) throws IOException{
        var disks = storage instanceof com.rieno.gadgetsandgizmos.lib.script.ScriptPooledStorage pool ? pool.disks() : List.of(storage);
        List<Object> result = new java.util.ArrayList<>();
        for(var disk : disks) result.add(disk.location("").volume());
        return List.copyOf(result);
    }
    public static PortableMediaMount connected(com.rieno.gadgetsandgizmos.lib.script.ScriptFileStorage storage, java.util.function.BooleanSupplier active) throws IOException{
        var disks = new java.util.ArrayList<com.rieno.gadgetsandgizmos.lib.script.ScriptFileStorage>();
        for(var disk : signature(storage)){
            if(!(disk instanceof com.rieno.gadgetsandgizmos.lib.script.ScriptFileStorage files)) throw new IOException("Storage cannot be mounted");
            disks.add(files);
        }
        var files = storage instanceof com.rieno.gadgetsandgizmos.lib.script.ScriptPooledStorage pool
                ? new com.rieno.gadgetsandgizmos.lib.script.ScriptPooledStorage(disks, pool.reservation()) : disks.getFirst();
        return new PortableMediaMount(new com.rieno.gadgetsandgizmos.lib.script.ScriptAvailableStorage(files, active),
                com.rieno.gadgetsandgizmos.lib.script.ScriptStorageCapacity.of(files, ""));
    }
    @Override public boolean exists(String path) throws IOException{ return storage.exists(path); }
    @Override public boolean isDirectory(String path) throws IOException{ return storage.directory(path); }
    @Override public void list(String path, List<String> contents) throws IOException{ storage.list(path).forEach(entry -> contents.add(entry.name())); }
    @Override public long getSize(String path) throws IOException{ return storage.directory(path) ? 0 : storage.read(path).length; }
    @Override public long getCapacity(){ return capacity.capacity(); }
    @Override public long getRemainingSpace() throws IOException{ storage.exists(""); return Math.max(0, capacity.capacity() - capacity.used()); }
    @Override public void makeDirectory(String path) throws IOException{ storage.mkdir(path); }
    @Override public void delete(String path) throws IOException{ storage.delete(path); }
    @Override public void rename(String path, String dest) throws IOException{ storage.move(path, dest); }
    @Override public SeekableByteChannel openForRead(String path) throws IOException{ return new Channel(path, false, false, false); }
    @Override public SeekableByteChannel openFile(String path, Set<OpenOption> options) throws IOException{
        return new Channel(path, options.contains(StandardOpenOption.WRITE) || options.contains(StandardOpenOption.APPEND),
                options.contains(StandardOpenOption.TRUNCATE_EXISTING), options.contains(StandardOpenOption.APPEND));
    }
    private final class Channel implements SeekableByteChannel{
        private final String path;
        private final boolean writable;
        private byte[] data;
        private int position;
        private boolean open = true;
        private Channel(String path, boolean writable, boolean truncate, boolean append) throws IOException{
            this.path = path; this.writable = writable;
            data = !truncate && storage.exists(path) ? storage.read(path) : new byte[0];
            if(writable && (truncate || !storage.exists(path))) storage.write(path, data);
            if(!writable && !storage.exists(path)) throw new java.nio.file.NoSuchFileException(path);
            position = append ? data.length : 0;
        }
        private void check() throws IOException{ if(!open) throw new java.nio.channels.ClosedChannelException(); storage.exists(path); }
        @Override public int read(ByteBuffer target) throws IOException{
            check(); if(position >= data.length) return -1;
            int count = Math.min(target.remaining(), data.length - position); target.put(data, position, count); position += count; return count;
        }
        @Override public int write(ByteBuffer source) throws IOException{
            check(); if(!writable) throw new java.nio.channels.NonWritableChannelException();
            int count = source.remaining();
            if(count > com.rieno.gadgetsandgizmos.lib.script.ScriptFiles.MAX_FILE_BYTES - position) throw new IOException("The file exceeds 1 MiB");
            byte[] next = Arrays.copyOf(data, Math.max(data.length, position + count)); source.get(next, position, count);
            storage.write(path, next); data = next; position += count; return count;
        }
        @Override public long position() throws IOException{ check(); return position; }
        @Override public SeekableByteChannel position(long value) throws IOException{
            check(); if(value < 0 || value > com.rieno.gadgetsandgizmos.lib.script.ScriptFiles.MAX_FILE_BYTES) throw new IOException("Invalid file position");
            position = (int)value; return this;
        }
        @Override public long size() throws IOException{ check(); return data.length; }
        @Override public SeekableByteChannel truncate(long size) throws IOException{
            check(); if(!writable) throw new java.nio.channels.NonWritableChannelException();
            if(size < 0 || size > Integer.MAX_VALUE) throw new IOException("Invalid file size");
            if(size < data.length){ byte[] next = Arrays.copyOf(data, (int)size); storage.write(path, next); data = next; }
            position = Math.min(position, data.length); return this;
        }
        @Override public boolean isOpen(){ return open; }
        @Override public void close(){ open = false; }
    }
}
