package com.rieno.gadgetsandgizmos.lib.script;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// Allocate human-readable media directories only when a file is first created
public final class ScriptMediaDirectories{
    public enum Kind{
        SSD("SSD"), MINIDISK("minidisk");
        private final String folder;
        Kind(String folder){ this.folder = folder; }
        public String folder(){ return folder; }
    }
    private static final class Entry{
        final Kind kind;
        final int index;
        final String source;
        boolean written;
        Entry(Kind kind, int index, String source, boolean written){ this.kind = kind; this.index = index; this.source = source; this.written = written; }
    }
    private final Path base;
    private final Map<UUID, Entry> entries = new HashMap<>();
    private final Map<UUID, Kind> preferred = new HashMap<>();
    private final Map<UUID, ScriptDirectoryStorage> volumes = new HashMap<>();
    private final Map<Kind, Integer> next = new EnumMap<>(Kind.class);
    private final Set<UUID> writing = new HashSet<>();
    public ScriptMediaDirectories(Path base) throws IOException{
        this.base = base.toAbsolutePath().normalize(); safe(this.base); load();
    }
    public static ScriptMediaDirectories forWorld(Path world) throws IOException{
        Path base = world.toAbsolutePath().normalize().resolve("gadgetsngizmos");
        Path previous = world.toAbsolutePath().normalize().resolve("gadgetsandgizmos");
        relocate(previous, base);
        return new ScriptMediaDirectories(base);
    }
    // Consolidate only media-owned entries; the shared root's other contents stay in place
    private static void relocate(Path previous, Path base) throws IOException{
        safe(previous); safe(base);
        if(!Files.exists(previous, LinkOption.NOFOLLOW_LINKS)) return;
        if(!Files.isDirectory(previous, LinkOption.NOFOLLOW_LINKS)
                || Files.exists(base, LinkOption.NOFOLLOW_LINKS) && !Files.isDirectory(base, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("The media root is not a directory");
        String[] owned = {"SSD", "minidisk", "media", "media-index.json"};
        for(String name : owned) verifyRelocation(previous.resolve(name), base.resolve(name));
        for(String name : owned) moveRelocation(previous.resolve(name), base.resolve(name));
        try{ Files.delete(previous); }catch(java.nio.file.DirectoryNotEmptyException ignored){}
    }
    private static void verifyRelocation(Path source, Path destination) throws IOException{
        safe(source); safe(destination);
        if(!Files.exists(source, LinkOption.NOFOLLOW_LINKS)) return;
        if(Files.isDirectory(source, LinkOption.NOFOLLOW_LINKS)){
            if(Files.exists(destination, LinkOption.NOFOLLOW_LINKS) && !Files.isDirectory(destination, LinkOption.NOFOLLOW_LINKS))
                throw new IOException("Conflicting media path: " + destination);
            try(var children = Files.list(source)){
                for(Path child : children.toList()) verifyRelocation(child, destination.resolve(child.getFileName()));
            }
        }else{
            if(!Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Unsupported media file: " + source);
            if(Files.exists(destination, LinkOption.NOFOLLOW_LINKS)
                    && (!Files.isRegularFile(destination, LinkOption.NOFOLLOW_LINKS) || Files.mismatch(source, destination) != -1))
                throw new IOException("Conflicting media file: " + destination);
        }
    }
    private static void moveRelocation(Path source, Path destination) throws IOException{
        if(!Files.exists(source, LinkOption.NOFOLLOW_LINKS)) return;
        verifyRelocation(source, destination);
        if(!Files.exists(destination, LinkOption.NOFOLLOW_LINKS)){
            Files.createDirectories(destination.getParent());
            try{ Files.move(source, destination, StandardCopyOption.ATOMIC_MOVE); }
            catch(java.nio.file.AtomicMoveNotSupportedException ex){ Files.move(source, destination); }
        }else if(Files.isDirectory(source, LinkOption.NOFOLLOW_LINKS)){
            try(var children = Files.list(source)){
                for(Path child : children.toList()) moveRelocation(child, destination.resolve(child.getFileName()));
            }
            Files.delete(source);
        }else Files.delete(source);
    }
    public ScriptDirectoryStorage open(UUID id, Kind kind, long capacity){
        java.util.Objects.requireNonNull(id); java.util.Objects.requireNonNull(kind);
        if(capacity < 1) throw new IllegalArgumentException("Capacity must be positive");
        ScriptDirectoryStorage storage;
        synchronized(this){
            preferred.put(id, kind);
            storage = volumes.computeIfAbsent(id, key -> new ScriptDirectoryStorage(new ScriptDirectoryStorage.DirectoryRoot(){
                @Override public Optional<Path> existing() throws IOException{ return resolve(key, false); }
                @Override public Path create() throws IOException{ return createDirectory(key); }
                @Override public void written() throws IOException{ committed(key); }
                @Override public void discardEmpty() throws IOException{ discard(key); }
            }, capacity));
        }
        if(storage.capacity() != capacity) storage.capacity(capacity);
        return storage;
    }
    private Path path(String relative) throws IOException{
        Path target = base.resolve(ScriptFiles.path(relative)).normalize();
        if(!target.startsWith(base) || target.equals(base)) throw new IOException("Invalid media directory");
        safe(target); return target;
    }
    private static void safe(Path target) throws IOException{
        for(Path part = target; part != null; part = part.getParent())
            if(Files.isSymbolicLink(part)) throw new IOException("Symbolic links are unavailable in media storage");
    }
    private Path target(Entry entry) throws IOException{ return path(entry.kind.folder() + "/" + entry.index); }
    private boolean containsFiles(Path directory) throws IOException{
        safe(directory);
        if(!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) throw new IOException("The media directory is unavailable");
        boolean found = false;
        try(var stream = Files.walk(directory)){
            var iterator = stream.iterator();
            while(iterator.hasNext()){
                Path file = iterator.next(); safe(file);
                if(Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) found = true;
            }
        }
        return found;
    }
    // Only remove empty directories; a concurrent external file creation stops cleanup
    private void removeEmpty(Path directory) throws IOException{
        if(directory == null || !Files.exists(directory, LinkOption.NOFOLLOW_LINKS)) return;
        if(!directory.toAbsolutePath().normalize().startsWith(base) || directory.equals(base)) throw new IOException("Invalid media cleanup directory");
        if(containsFiles(directory)) return;
        java.util.List<Path> directories;
        try(var stream = Files.walk(directory)){ directories = stream.sorted(java.util.Comparator.reverseOrder()).toList(); }
        for(Path folder : directories){
            if(!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)) return;
            safe(folder);
            try{ Files.delete(folder); }catch(java.nio.file.DirectoryNotEmptyException ex){ return; }
        }
    }
    private Path recover(Entry entry) throws IOException{
        Path destination = target(entry);
        Path source = entry.source == null ? null : path(entry.source);
        if(Files.exists(destination, LinkOption.NOFOLLOW_LINKS)){
            if(!Files.isDirectory(destination, LinkOption.NOFOLLOW_LINKS)) throw new IOException("The media path is not a directory");
            if(source != null && Files.exists(source, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Both old and new media directories exist; neither was overwritten");
            return destination;
        }
        if(source != null && Files.exists(source, LinkOption.NOFOLLOW_LINKS)){
            containsFiles(source); safe(destination.getParent()); Files.createDirectories(destination.getParent());
            try{ Files.move(source, destination, StandardCopyOption.ATOMIC_MOVE); }
            catch(java.nio.file.AtomicMoveNotSupportedException ex){ Files.move(source, destination); }
            return destination;
        }
        return null;
    }
    private synchronized Optional<Path> resolve(UUID id, boolean create) throws IOException{
        Kind kind = preferred.getOrDefault(id, Kind.SSD);
        Entry entry = entries.get(id); Path directory = entry == null ? null : recover(entry);
        if(entry != null && !entry.written && !writing.contains(id)){
            if(directory != null && containsFiles(directory)){ entry.written = true; save(); }
            else{ removeEmpty(directory); entries.remove(id); save(); entry = null; directory = null; }
        }
        if(entry != null && entry.kind != kind){
            entry = reserve(id, kind, directory, entry.written); directory = recover(entry);
        }
        if(entry == null){
            Path legacy = path("media/" + id);
            if(Files.exists(legacy, LinkOption.NOFOLLOW_LINKS)){
                if(containsFiles(legacy)){ entry = reserve(id, kind, legacy, true); directory = recover(entry); }
                else{
                    removeEmpty(legacy);
                    try{ Files.delete(legacy.getParent()); }catch(java.nio.file.DirectoryNotEmptyException | java.nio.file.NoSuchFileException ignored){}
                }
            }
            if(entry == null && create) entry = reserve(id, kind, null, false);
        }
        if(entry == null) return Optional.empty();
        if(directory == null && create){ directory = target(entry); Files.createDirectories(directory); }
        return Optional.ofNullable(directory);
    }
    private synchronized Path createDirectory(UUID id) throws IOException{
        writing.add(id);
        try{ return resolve(id, true).orElseThrow(() -> new IOException("The media directory is unavailable")); }
        catch(IOException | RuntimeException ex){ writing.remove(id); throw ex; }
    }
    private synchronized void committed(UUID id) throws IOException{
        writing.remove(id); var entry = entries.get(id);
        if(entry != null && !entry.written){ entry.written = true; save(); }
    }
    private synchronized void discard(UUID id) throws IOException{
        writing.remove(id); var entry = entries.get(id);
        if(entry == null || entry.written) return;
        Path directory = recover(entry);
        if(directory != null && containsFiles(directory)){ entry.written = true; save(); return; }
        removeEmpty(directory); entries.remove(id); save();
    }
    private Entry reserve(UUID id, Kind kind, Path source, boolean written) throws IOException{
        int index = next.getOrDefault(kind, 0); Path folder = path(kind.folder());
        if(Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)) try(var stream = Files.list(folder)){
            for(var candidate : stream.toList()) try{
                int existing = Integer.parseInt(candidate.getFileName().toString());
                if(existing >= index){ if(existing == Integer.MAX_VALUE) throw new IOException("Media directory numbers are exhausted"); index = existing + 1; }
            }catch(NumberFormatException ignored){}
        }
        if(index == Integer.MAX_VALUE) throw new IOException("Media directory numbers are exhausted");
        var entry = new Entry(kind, index, source == null ? null : base.relativize(source).toString().replace('\\', '/'), written);
        Entry previous = entries.put(id, entry); int oldNext = next.getOrDefault(kind, 0); next.put(kind, index + 1);
        try{ save(); }catch(IOException ex){ if(previous == null) entries.remove(id); else entries.put(id, previous); next.put(kind, oldNext); throw ex; }
        return entry;
    }
    private void load() throws IOException{
        Path file = path("media-index.json"); if(!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) return;
        try{
            var data = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            if(data.get("version").getAsInt() != 1) throw new IOException("Unsupported media directory index");
            var counters = data.getAsJsonObject("next");
            for(Kind kind : Kind.values()) next.put(kind, Math.max(0, counters.get(kind.folder()).getAsInt()));
            for(var item : data.getAsJsonObject("media").entrySet()){
                UUID id = UUID.fromString(item.getKey()); var value = item.getValue().getAsJsonObject();
                Kind kind = Kind.valueOf(value.get("kind").getAsString()); int index = value.get("index").getAsInt();
                if(index < 0 || index == Integer.MAX_VALUE) throw new IOException("Invalid media directory number");
                String source = value.has("source") ? value.get("source").getAsString() : null; if(source != null) path(source);
                entries.put(id, new Entry(kind, index, source, value.get("written").getAsBoolean()));
                next.put(kind, Math.max(next.getOrDefault(kind, 0), index + 1));
            }
        }catch(RuntimeException ex){ throw new IOException("Cannot read the media directory index", ex); }
    }
    private void save() throws IOException{
        safe(base); Files.createDirectories(base);
        var data = new JsonObject(); data.addProperty("version", 1); var counters = new JsonObject(); var media = new JsonObject();
        for(Kind kind : Kind.values()) counters.addProperty(kind.folder(), next.getOrDefault(kind, 0));
        entries.forEach((id, entry) -> {
            var value = new JsonObject(); value.addProperty("kind", entry.kind.name()); value.addProperty("index", entry.index); value.addProperty("written", entry.written);
            if(entry.source != null) value.addProperty("source", entry.source); media.add(id.toString(), value);
        });
        data.add("next", counters); data.add("media", media);
        Path file = path("media-index.json"), temporary = Files.createTempFile(base, ".media-index-", ".tmp");
        try{
            Files.writeString(temporary, new GsonBuilder().setPrettyPrinting().create().toJson(data), StandardCharsets.UTF_8);
            try{ Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch(java.nio.file.AtomicMoveNotSupportedException ex){ Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING); }
        }finally{ Files.deleteIfExists(temporary); }
    }
}
