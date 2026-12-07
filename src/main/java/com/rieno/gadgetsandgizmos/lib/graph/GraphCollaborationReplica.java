package com.rieno.gadgetsandgizmos.lib.graph;

import com.rieno.gadgetsandgizmos.lib.graph.edit.GraphDocumentPatch;
import net.minecraft.nbt.CompoundTag;

import java.util.*;

/** Optimistic local edits rebased over authoritative changes, with at most one sent and one coalesced unsent command. */
public final class GraphCollaborationReplica{
    public record Command(long id, long base, CompoundTag patch){}
    private static final class Pending{
        final long id, created;
        CompoundTag before, patch;
        boolean sent;
        Pending(long id, long created, CompoundTag before, CompoundTag patch){ this.id = id; this.created = created; this.before = before; this.patch = patch; }
    }
    private final Set<String> localFields;
    private final ArrayDeque<Pending> pending = new ArrayDeque<>();
    private final Map<String, Long> deleted = new HashMap<>();
    private CompoundTag canonical, optimistic;
    private long revision, commands;

    public GraphCollaborationReplica(CompoundTag initial, long revision, Set<String> localFields){
        this.localFields = Set.copyOf(localFields); canonical = initial.copy(); this.localFields.forEach(canonical::remove); optimistic = canonical.copy(); this.revision = revision;
    }

    public long revision(){ return revision; }
    public boolean pending(){ return !pending.isEmpty(); }
    public CompoundTag document(){ return optimistic.copy(); }

    public void edit(CompoundTag desired){
        var change = GraphDocumentPatch.between(optimistic, desired, localFields);
        if(change.isEmpty()) return;
        Pending last = pending.peekLast();
        if(last != null && !last.sent){
            last.patch = GraphDocumentPatch.between(last.before, desired, localFields);
            if(last.patch.isEmpty()) pending.removeLast();
        }
        else pending.add(new Pending(++commands, revision, optimistic.copy(), change));
        optimistic = desired.copy(); localFields.forEach(optimistic::remove);
    }

    public Command next(){
        Pending first = pending.peekFirst();
        if(first == null || first.sent) return null;
        first.sent = true;
        return new Command(first.id, first.created, first.patch.copy());
    }

    public boolean awaitingAcknowledgement(long command){ return !pending.isEmpty() && pending.peekFirst().id <= command; }
    public boolean acknowledge(long command){
        if(!awaitingAcknowledgement(command)) return false;
        while(!pending.isEmpty() && pending.peekFirst().id <= command) pending.removeFirst();
        rebase(); return true;
    }

    /** Apply the authoritative stream in order, acknowledge local intent, then replay remaining local intent. */
    public boolean receive(long base, long nextRevision, CompoundTag patch, long acknowledged){
        if(base != revision || nextRevision < revision) return false;
        if(nextRevision == revision && patch.isEmpty()){ acknowledge(acknowledged); return true; }
        GraphDocumentPatch.apply(canonical, patch);
        for(String path : GraphDocumentPatch.deletedRecords(patch)) deleted.put(path, nextRevision);
        revision = nextRevision;
        while(!pending.isEmpty() && pending.peekFirst().id <= acknowledged) pending.removeFirst();
        rebase(); return true;
    }

    public void reset(CompoundTag snapshot, long revision){
        reset(snapshot, revision, -1);
    }

    public void reset(CompoundTag snapshot, long revision, long acknowledged){
        canonical = snapshot.copy(); localFields.forEach(canonical::remove); this.revision = revision;
        while(!pending.isEmpty() && pending.peekFirst().id <= acknowledged) pending.removeFirst();
        pending.forEach(command -> command.sent = false); rebase();
    }

    public void reject(long id){ pending.removeIf(command -> command.id == id); rebase(); }

    private void rebase(){
        optimistic = canonical.copy();
        for(Pending command : pending){
            command.before = optimistic.copy();
            GraphDocumentPatch.apply(optimistic, command.patch, path -> deleted.getOrDefault(path, -1L) <= command.created);
        }
        deleted.values().removeIf(value -> value < revision - 4096);
    }
}
