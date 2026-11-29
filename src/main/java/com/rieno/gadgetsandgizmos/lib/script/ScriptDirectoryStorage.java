package com.rieno.gadgetsandgizmos.lib.script;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

// Keep a quota-limited volume inside its own directory, excluding symlinks and escaping paths
public final class ScriptDirectoryStorage implements ScriptFileStorage, ScriptStorageCapacity{
    public interface DirectoryRoot{
        java.util.Optional<Path> existing() throws IOException;
        Path create() throws IOException;
        default void written() throws IOException{}
        default void discardEmpty() throws IOException{}
    }
    private final DirectoryRoot root;
    private final java.util.Set<String> pendingDirectories = new java.util.LinkedHashSet<>(java.util.Set.of(""));
    private volatile long capacity;
    public ScriptDirectoryStorage(Path root, long capacity) throws IOException{
        this(new DirectoryRoot(){
            private final Path path = root.toAbsolutePath().normalize();
            @Override public java.util.Optional<Path> existing(){ return java.util.Optional.of(path); }
            @Override public Path create() throws IOException{ Files.createDirectories(path); return path; }
        }, capacity);
        this.root.create(); checked("");
    }
    public ScriptDirectoryStorage(DirectoryRoot root, long capacity){
        if(capacity < 1) throw new IllegalArgumentException("Capacity must be positive");
        this.root = java.util.Objects.requireNonNull(root);
        this.capacity = capacity;
    }
    public long capacity(){ return capacity; }
    public synchronized void capacity(long value){
        if(value < 1) throw new IllegalArgumentException("Capacity must be positive");
        capacity = value;
    }
    private Path checked(String path) throws IOException{
        ScriptFiles.path(path); var directory = root.existing();
        return directory.isEmpty() ? null : checked(directory.get(), path);
    }
    private static Path checked(Path root, String path) throws IOException{
        Path base = root.toAbsolutePath().normalize(); Path target = base.resolve(ScriptFiles.path(path)).normalize();
        if(!target.startsWith(base)) throw new IOException("Invalid storage path");
        for(Path part = target; part != null; part = part.getParent()){
            if(Files.isSymbolicLink(part)) throw new IOException("Symbolic links are unavailable in media storage");
        }
        return target;
    }
    @Override public synchronized java.util.Optional<Path> localPath(String path) throws IOException{
        Path candidate = checked(path); if(candidate == null) return java.util.Optional.empty();
        Path file = candidate.toRealPath();
        return file.startsWith(checked("").toRealPath()) ? java.util.Optional.of(file) : java.util.Optional.empty();
    }
    @Override public Location location(String path){ return new Location(this, ScriptFiles.path(path)); }
    @Override public synchronized boolean exists(String path) throws IOException{
        Path file = checked(path); return file == null ? pendingDirectories.contains(path) : Files.exists(file, LinkOption.NOFOLLOW_LINKS);
    }
    @Override public synchronized boolean directory(String path) throws IOException{
        Path file = checked(path); return file == null ? pendingDirectories.contains(path) : Files.isDirectory(file, LinkOption.NOFOLLOW_LINKS);
    }
    @Override public synchronized boolean readOnly(String path) throws IOException{ checked(path); return false; }
    @Override public synchronized List<Entry> list(String path) throws IOException{
        List<Entry> entries = new ArrayList<>();
        Path directory = checked(path);
        if(directory == null){
            if(!pendingDirectories.contains(path)) throw new IOException("The directory is unavailable");
            String prefix = path.isEmpty() ? "" : path + "/";
            for(String candidate : pendingDirectories) if(candidate.startsWith(prefix) && !candidate.equals(path)){
                String name = candidate.substring(prefix.length()); if(!name.contains("/")) entries.add(new Entry(name, true, false));
            }
            entries.sort(java.util.Comparator.comparing(Entry::name)); return List.copyOf(entries);
        }
        try(var stream = Files.list(directory)){
            for(Path file : stream.sorted().toList()){
                String name = file.getFileName().toString();
                entries.add(new Entry(name, directory(ScriptFiles.child(path, name)), false));
            }
        }
        return List.copyOf(entries);
    }
    public synchronized long used() throws IOException{
        Path directory = checked(""); if(directory == null) return 0;
        long size = 0; int entries = 0;
        try(var stream = Files.walk(directory)){
            var iterator = stream.iterator();
            while(iterator.hasNext()){
                Path file = iterator.next();
                if(++entries > ScriptFiles.MAX_COPY_ENTRIES) throw new IOException("The disk contains too many files");
                if(Files.isSymbolicLink(file)) throw new IOException("Symbolic links are unavailable in media storage");
                if(Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) size += Files.size(file);
            }
        }
        return size;
    }
    @Override public synchronized byte[] read(String path) throws IOException{
        Path file = checked(path);
        if(file == null) throw new java.nio.file.NoSuchFileException(path);
        if(Files.size(file) > ScriptFiles.MAX_FILE_BYTES) throw new IOException("The file exceeds 1 MiB");
        try(var stream = Files.newInputStream(file)){
            byte[] data = stream.readNBytes(ScriptFiles.MAX_FILE_BYTES + 1);
            if(data.length > ScriptFiles.MAX_FILE_BYTES) throw new IOException("The file exceeds 1 MiB");
            return data;
        }
    }
    @Override public synchronized void write(String path, byte[] data) throws IOException{
        ScriptFiles.writable(this, path);
        if(data.length > ScriptFiles.MAX_FILE_BYTES) throw new IOException("The file exceeds 1 MiB");
        if(directory(path)) throw new IOException("Cannot write a directory");
        Path previousFile = checked(path);
        long previous = previousFile != null && Files.isRegularFile(previousFile) ? Files.size(previousFile) : 0;
        long available = capacity - used() + previous;
        if(data.length > available) throw new ScriptStorageFullException(data.length, available);
        if(!directory(ScriptFiles.parent(path))) throw new IOException("The parent directory is unavailable");
        Path temporary = null;
        try{
            Path base = root.create();
            for(String directory : pendingDirectories) if(!directory.isEmpty()) Files.createDirectories(checked(base, directory));
            Path file = checked(base, path);
            temporary = Files.createTempFile(file.getParent(), ".write-", ".tmp");
            Files.write(temporary, data);
            try{ Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch(java.nio.file.AtomicMoveNotSupportedException ex){ Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING); }
            root.written(); pendingDirectories.clear(); pendingDirectories.add("");
        }catch(IOException | RuntimeException ex){
            if(temporary != null) try{ Files.deleteIfExists(temporary); }catch(IOException cleanup){ ex.addSuppressed(cleanup); }
            try{ root.discardEmpty(); }catch(IOException cleanup){ ex.addSuppressed(cleanup); }
            throw ex;
        }finally{ if(temporary != null) Files.deleteIfExists(temporary); }
    }
    @Override public synchronized void mkdir(String path) throws IOException{
        ScriptFiles.writable(this, path);
        if(used() >= capacity) throw new ScriptStorageFullException(1, 0);
        Path target = checked(path);
        if(target != null){ Files.createDirectories(target); return; }
        var added = new java.util.LinkedHashSet<String>();
        String directory = path;
        while(!directory.isEmpty()){
            if(!pendingDirectories.contains(directory)) added.add(directory);
            directory = ScriptFiles.parent(directory);
        }
        if(pendingDirectories.size() + added.size() > ScriptFiles.MAX_COPY_ENTRIES) throw new IOException("The disk contains too many files");
        pendingDirectories.addAll(added);
    }
    @Override public synchronized void delete(String path) throws IOException{
        ScriptFiles.writable(this, path);
        Path target = checked(path);
        if(target == null){ pendingDirectories.removeIf(directory -> directory.equals(path) || directory.startsWith(path + "/")); return; }
        if(!Files.exists(target)) return;
        List<Path> files;
        try(var stream = Files.walk(target)){ files = stream.sorted(java.util.Comparator.reverseOrder()).toList(); }
        Path base = checked("");
        for(Path file : files) checked(base, base.relativize(file).toString().replace('\\', '/'));
        for(Path file : files) Files.delete(file);
    }
    @Override public synchronized void move(String path, String dest) throws IOException{
        ScriptFiles.writable(this, path); ScriptFiles.writable(this, dest);
        if(dest.equals(path) || dest.startsWith(path + "/")) throw new IOException("Cannot move a directory into itself");
        Path from = checked(path);
        if(from != null){ Files.move(from, checked(dest)); return; }
        if(!pendingDirectories.contains(path)) throw new java.nio.file.NoSuchFileException(path);
        if(pendingDirectories.contains(dest) || !pendingDirectories.contains(ScriptFiles.parent(dest))) throw new IOException("The destination is unavailable");
        var moved = new ArrayList<String>();
        for(String directory : pendingDirectories) if(directory.equals(path) || directory.startsWith(path + "/")) moved.add(dest + directory.substring(path.length()));
        pendingDirectories.removeIf(directory -> directory.equals(path) || directory.startsWith(path + "/")); pendingDirectories.addAll(moved);
    }
}
