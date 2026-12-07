package com.rieno.gadgetsandgizmos.lib.graph;

import com.rieno.gadgetsandgizmos.lib.graph.edit.GraphDocumentPatch;
import net.minecraft.nbt.CompoundTag;

import java.util.*;
import java.util.function.UnaryOperator;

/** One authoritative shared draft. Mutations, validation and presence run on the owning server thread. */
public final class GraphCollaboration{
    public record Change(long base, long revision, UUID author, long command, CompoundTag patch){
        public Change{ patch = patch.copy(); }
    }
    public record Cursor(UUID player, String name, String scope, double x, double y, int color, long tick){
        public Cursor{
            Objects.requireNonNull(player); Objects.requireNonNull(name); Objects.requireNonNull(scope);
            if(name.length() > 64 || scope.length() > 256 || !Double.isFinite(x) || !Double.isFinite(y) || Math.abs(x) > 1e7 || Math.abs(y) > 1e7) throw new IllegalArgumentException("Invalid graph cursor");
        }
    }

    private static final int MAX_PEERS = 32, HISTORY = 4096;
    private final Set<String> localFields;
    private final Map<UUID, Long> commands = new HashMap<>();
    private final Map<UUID, Cursor> cursors = new LinkedHashMap<>();
    private final Map<String, Long> deleted = new HashMap<>();
    private final ArrayDeque<Change> history = new ArrayDeque<>();
    private CompoundTag document;
    private long revision, presenceRevision;
    private long historyFloor, historyBytes;

    public GraphCollaboration(CompoundTag initial, Set<String> localFields){
        this.localFields = Set.copyOf(localFields); document = initial.copy(); this.localFields.forEach(document::remove);
    }

    public boolean join(UUID player){
        if(commands.containsKey(player)) return true;
        if(commands.size() >= MAX_PEERS) return false;
        commands.put(player, -1L); presenceRevision++; return true;
    }

    public void leave(UUID player){ if(commands.remove(player) != null){ cursors.remove(player); presenceRevision++; } }
    public boolean contains(UUID player){ return commands.containsKey(player); }
    public boolean empty(){ return commands.isEmpty(); }
    public int members(){ return commands.size(); }
    public long revision(){ return revision; }
    public long presenceRevision(){ return presenceRevision; }
    public long acknowledged(UUID player){ return commands.getOrDefault(player, -1L); }
    public CompoundTag snapshot(){ return document.copy(); }
    public List<Cursor> cursors(){ return List.copyOf(cursors.values()); }
    public List<Change> changes(long after){
        if(after < 0 || after > revision || after < revision && history.isEmpty() || !history.isEmpty() && after < history.getFirst().base()) return null;
        return history.stream().filter(change -> change.revision() > after).toList();
    }

    /** Reconcile a host save/import without replacing memberships or pending command acknowledgements. */
    public Change replace(CompoundTag next){
        next = next.copy(); localFields.forEach(next::remove);
        var patch = GraphDocumentPatch.between(document, next, localFields);
        long before = revision;
        if(!patch.isEmpty()){
            document = next; revision++;
            for(String path : GraphDocumentPatch.deletedRecords(patch)) deleted.put(path, revision);
            trimDeleted();
            remember(new Change(before, revision, null, -1, patch));
        }
        return new Change(before, revision, null, -1, patch);
    }

    /** Disjoint fields merge; explicit concurrent writes use server order. Stale edits never recreate deleted records. */
    public Change edit(UUID player, long command, long base, CompoundTag patch, UnaryOperator<CompoundTag> validate){
        Long last = commands.get(player);
        if(last == null || command <= last || base < Math.max(historyFloor, revision - HISTORY) || base > revision || patch.sizeInBytes() > 4 * 1024 * 1024) return null;
        CompoundTag candidate = document.copy();
        GraphDocumentPatch.apply(candidate, patch, path -> deleted.getOrDefault(path, -1L) <= base);
        localFields.forEach(candidate::remove);
        candidate = validate.apply(candidate);
        if(candidate == null) return null;
        localFields.forEach(candidate::remove);
        CompoundTag change = GraphDocumentPatch.between(document, candidate, localFields);
        long previous = revision;
        if(!change.isEmpty()){
            document = candidate.copy(); revision++;
            for(String path : GraphDocumentPatch.deletedRecords(change)) deleted.put(path, revision);
            trimDeleted();
        }
        commands.put(player, command);
        var result = new Change(previous, revision, player, command, change);
        if(!change.isEmpty()) remember(result);
        return result;
    }

    private void remember(Change change){
        history.addLast(change); historyBytes += change.patch().sizeInBytes();
        while(history.size() > 512 || historyBytes > 8 * 1024 * 1024) historyBytes -= history.removeFirst().patch().sizeInBytes();
    }

    private void trimDeleted(){
        deleted.values().removeIf(value -> value < revision - HISTORY);
        if(deleted.size() > 65536){ deleted.clear(); historyFloor = revision; }
    }

    public boolean cursor(UUID player, String name, String scope, double x, double y, int color, long tick){
        if(!commands.containsKey(player)) return false;
        var next = new Cursor(player, name, scope, x, y, color, tick); var prev = cursors.get(player);
        if(prev != null && tick >= prev.tick() && tick - prev.tick() < 2) return false;
        if(prev != null && prev.scope().equals(scope) && prev.x() == x && prev.y() == y){
            cursors.put(player, next); return false;
        }
        cursors.put(player, next); presenceRevision++; return true;
    }

    public void expireCursors(long tick){
        if(cursors.values().removeIf(cursor -> tick < cursor.tick() || tick - cursor.tick() > 60)) presenceRevision++;
    }
}
