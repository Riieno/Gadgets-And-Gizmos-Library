package com.rieno.gadgetsandgizmos.lib.graph;

import com.rieno.gadgetsandgizmos.lib.graph.edit.GraphDocumentPatch;
import net.minecraft.nbt.*;

import java.util.*;

public final class GraphCollaborationChecks{
    private static int checks;
    private static final Set<String> LOCAL = Set.of("Revision", "ViewportX", "ViewportY", "ViewportZoom");
    private static void check(boolean valid, String message){ if(!valid) throw new AssertionError(message); checks++; }
    private static CompoundTag graph(){
        var graph = new CompoundTag(); var nodes = new ListTag();
        for(int index = 0; index < 8; index++){ var node = new CompoundTag(); node.putString("Id", "node" + index); node.putDouble("X", 0); var data = new CompoundTag(); data.putDouble("Value", index); node.put("Data", data); nodes.add(node); }
        graph.put("Nodes", nodes); graph.put("Edges", new ListTag()); return graph;
    }
    private static void connections(){
        record Node(String id, String type) implements GraphModel.Node{}
        record Edge(String id, String fromNode, String fromPort, String toNode, String toPort) implements GraphModel.Edge{}
        var nodes = List.of(new Node("source", "number"), new Node("target", "action"));
        var edges = new ArrayList<>(List.of(new Edge("first", "source", "value", "target", "data"), new Edge("latest", "source", "value", "target", "data"),
                new Edge("exec1", "source", "exec", "target", "exec"), new Edge("exec2", "source", "exec", "target", "exec"), new Edge("orphan", "missing", "value", "target", "data")));
        com.rieno.gadgetsandgizmos.lib.graph.edit.GraphConnections.prune(nodes, edges, (target, port) -> port.equals("exec"));
        check(edges.size() == 3 && edges.stream().anyMatch(edge -> edge.id().equals("latest")), "Concurrent data rewires select the latest server-ordered connection");
        check(edges.stream().filter(edge -> edge.toPort().equals("exec")).count() == 2, "Connection normalization preserves permitted execution fan-in");
    }

    private static void presenceIsolation(){
        var state = new CompoundTag[]{graph()}; int[] reads = {0}, applied = {0}; UUID player = UUID.randomUUID();
        var editor = new com.rieno.gadgetsandgizmos.lib.client.graph.GraphCollaborationEditor(new com.rieno.gadgetsandgizmos.lib.client.graph.GraphCollaborationEditor.Host(){
            public CompoundTag document(){ reads[0]++; return state[0]; }
            public CompoundTag initialDocument(){ return graph(); }
            public void apply(CompoundTag document){ applied[0]++; state[0] = document; }
            public void send(CompoundTag message){}
            public void rejected(){ throw new AssertionError("Unexpected rejection"); }
            public void disabled(){}
            public UUID player(){ return player; }
        }, LOCAL);
        var baseline = new CompoundTag(); baseline.putBoolean("Enabled", true); baseline.putBoolean("Full", true); baseline.putLong("Revision", 0);
        baseline.putLong("Acknowledged", -1); baseline.put("Document", state[0].copy()); editor.receive(baseline);
        int beforeReads = reads[0], beforeApply = applied[0];
        for(int tick = 0; tick < 1000; tick++){
            var message = new CompoundTag(); message.putBoolean("Enabled", true); message.putLong("Revision", 0); message.putLong("Acknowledged", -1);
            var cursors = new ListTag(); var cursor = new CompoundTag(); cursor.putUUID("Player", player); cursor.putString("Name", "First"); cursor.putDouble("X", tick); cursors.add(cursor);
            message.put("Presence", cursors); editor.receive(message);
        }
        check(reads[0] == beforeReads && applied[0] == beforeApply, "Cursor-only messages never serialize, replace or invalidate the graph document");
        check(editor.presence().getCompound(0).getDouble("X") == 999, "Cached presence retains the newest cursor without changing document state");
        state[0].getList("Nodes", Tag.TAG_COMPOUND).getCompound(0).getCompound("Data").putInt("Value", 42); editor.capture();
        beforeReads = reads[0];
        var presenceOnly = new CompoundTag(); presenceOnly.putBoolean("Enabled", true); presenceOnly.putLong("Revision", 0); presenceOnly.putLong("Acknowledged", -1); editor.receive(presenceOnly);
        check(reads[0] == beforeReads && editor.pending(), "Unacknowledged local edits survive cursor-only traffic without redundant document reads");
        editor.reset(); check(!editor.active() && editor.presence().isEmpty(), "Reset releases the independent presence overlay");
    }

    private static void references(){
        var data = new CompoundTag(); data.putInt("A", 1); data.putInt("B", 1);
        var next = data.copy(); next.putInt("B", 2);
        var references = new com.rieno.gadgetsandgizmos.lib.graph.edit.GraphDocumentReferences(); references.bind("node", data, next);
        check(data.getInt("B") == 2, "Open editor callbacks see remote data updates");
        data.putInt("A", 3); references.capture(Map.of("node", next));
        check(next.getInt("A") == 3 && next.getInt("B") == 2, "Open callbacks merge their local field edits into replaced record data");
        var history = new java.util.ArrayDeque<CompoundTag>(); var past = new CompoundTag(); past.putInt("A", 0); past.putInt("B", 1); history.add(past);
        var beforeRemote = next.copy(); var afterRemote = next.copy(); afterRemote.putInt("B", 7);
        GraphDocumentPatch.rebase(history, GraphDocumentPatch.between(beforeRemote, afterRemote), value -> value, value -> value);
        check(history.getFirst().getInt("A") == 0 && history.getFirst().getInt("B") == 7, "Undo snapshots retain local history and preserve concurrent remote fields");
        references.capture(Map.of()); data.putInt("A", 9); references.capture(Map.of("node", next));
        check(next.getInt("A") == 3, "Callbacks to deleted records cannot mutate a later replacement");
        int[] encoded = {0}; var cache = new GraphRuntimeValueStream.EncodingCache<CompoundTag>(value -> { encoded[0]++; return value.copy(); }, 1024);
        check(cache.encode(next, 1) == cache.encode(next, 1) && encoded[0] == 1, "Readers share encoding by immutable value identity within a tick");
        cache.encode(next, 2); check(encoded[0] == 2, "Encoding caches release prior publication epochs");
        var raw = new CompoundTag(); raw.putInt("Value", 4);
        var source = new GraphRuntimeJournal.Update<CompoundTag>(UUID.randomUUID(), 1, true,
                List.of(new GraphRuntimeJournal.Event<>(1, 1, 1, null, GraphRuntimeJournal.Channel.OUTPUT, "node:value", raw)));
        var snapshot = GraphRuntimeValueStream.snapshot(source, CompoundTag::copy); raw.putInt("Value", 8);
        check(snapshot.events().getFirst().value().getInt("Value") == 4, "Worker snapshots do not retain mutable producer payloads");
    }

    private static void inFlight(){
        var initial = graph(); var room = new GraphCollaboration(initial, LOCAL); var player = UUID.randomUUID(); room.join(player);
        var reordered = initial.copy(); var list = reordered.getList("Nodes", Tag.TAG_COMPOUND); list.add(list.remove(0));
        var applied = initial.copy(); GraphDocumentPatch.apply(applied, GraphDocumentPatch.between(initial, reordered));
        check(applied.equals(reordered), "Explicit record reordering preserves stable identities and visual stacking order");
        var replica = new GraphCollaborationReplica(initial, 0, LOCAL);
        var first = initial.copy(); first.getList("Nodes", Tag.TAG_COMPOUND).getCompound(0).putDouble("X", 10); replica.edit(first); var sent = replica.next();
        for(int index = 11; index < 100; index++){ var next = replica.document(); next.getList("Nodes", Tag.TAG_COMPOUND).getCompound(0).putDouble("X", index); replica.edit(next); }
        check(replica.next() == null, "Unacknowledged edits coalesce behind one in-flight command");
        var update = room.edit(player, sent.id(), sent.base(), sent.patch(), value -> value);
        replica.receive(update.base(), update.revision(), update.patch(), sent.id());
        var next = replica.next(); check(next != null, "The coalesced command becomes sendable after acknowledgment");
        update = room.edit(player, next.id(), next.base(), next.patch(), value -> value); replica.receive(update.base(), update.revision(), update.patch(), next.id());
        check(replica.document().equals(room.snapshot()) && !replica.pending(), "Rapid edits during transmission converge to the final local intent");
        var rejected = room.snapshot(); rejected.getList("Nodes", Tag.TAG_COMPOUND).getCompound(0).putDouble("X", 500); replica.edit(rejected); var command = replica.next();
        replica.reject(command.id()); replica.reset(room.snapshot(), room.revision(), room.acknowledged(player));
        check(replica.document().equals(room.snapshot()), "Rejected local intent rolls back to authoritative state");
        var undo = replica.document(); var modified = undo.copy(); modified.putString("Temporary", "edit"); replica.edit(modified); replica.edit(undo);
        check(!replica.pending(), "Reverting an unsent change clears the pending command");
        var malicious = new CompoundTag(); var replacement = new CompoundTag(); replacement.put("Nodes", initial.get("Nodes").copy()); malicious.put("Values", replacement);
        boolean refused = false; try{ GraphDocumentPatch.apply(initial.copy(), malicious); }catch(IllegalArgumentException expected){ refused = true; }
        check(refused, "Whole-list replacement cannot bypass identity and deletion rules");
    }

    public static void main(String[] args){
        connections(); presenceIsolation(); references(); inFlight();
        var initial = graph(); var room = new GraphCollaboration(initial, LOCAL);
        UUID[] players = new UUID[4]; GraphCollaborationReplica[] replicas = new GraphCollaborationReplica[4];
        for(int index = 0; index < 4; index++){ players[index] = UUID.randomUUID(); check(room.join(players[index]), "Four editors join"); replicas[index] = new GraphCollaborationReplica(initial, 0, LOCAL); }
        for(int wave = 1; wave <= 200; wave++){
            var commands = new GraphCollaborationReplica.Command[4];
            for(int index = 0; index < 4; index++){
                var desired = replicas[index].document(); desired.getList("Nodes", Tag.TAG_COMPOUND).getCompound(index).putDouble("X", wave * 10 + index);
                desired.getList("Nodes", Tag.TAG_COMPOUND).getCompound(index).getCompound("Data").putDouble("Value", wave + index);
                desired.putDouble("ViewportX", index * 100); replicas[index].edit(desired); commands[index] = replicas[index].next();
            }
            for(int editor = 3; editor >= 0; editor--){
                var command = commands[editor]; var change = room.edit(players[editor], command.id(), command.base(), command.patch(), value -> value);
                check(change != null, "Concurrent edits to different records merge without stale list offsets");
                for(int viewer = 0; viewer < 4; viewer++) check(replicas[viewer].receive(change.base(), change.revision(), change.patch(), viewer == editor ? change.command() : -1), "Every replica accepts the ordered shared stream");
            }
            for(var replica : replicas){ check(!replica.pending(), "Every command is acknowledged"); check(replica.document().equals(room.snapshot()), "All four replicas converge exactly"); }
            check(!room.snapshot().contains("ViewportX"), "Viewport changes remain local");
        }
        var before = room.snapshot(); var deleted = before.copy(); deleted.getList("Nodes", Tag.TAG_COMPOUND).remove(0);
        long base = room.revision(); var deletion = room.edit(players[0], 201, base, GraphDocumentPatch.between(before, deleted), value -> value);
        check(deletion != null, "Delete a record while another editor changes it");
        var stale = before.copy(); stale.getList("Nodes", Tag.TAG_COMPOUND).getCompound(0).getCompound("Data").putDouble("Value", 999);
        var change = room.edit(players[1], 201, base, GraphDocumentPatch.between(before, stale), value -> value);
        check(change != null && room.snapshot().getList("Nodes", Tag.TAG_COMPOUND).size() == 7, "A stale field edit cannot resurrect a deleted record");
        var empty = before.copy(); empty.getList("Nodes", Tag.TAG_COMPOUND).clear();
        change = room.edit(players[2], 201, base, GraphDocumentPatch.between(empty, before), value -> value);
        check(change != null && room.snapshot().getList("Nodes", Tag.TAG_COMPOUND).size() == 7, "A stale add cannot resurrect a deleted record");
        check(room.edit(players[2], 201, room.revision(), new CompoundTag(), value -> value) == null, "Duplicate commands cannot apply twice");
        before = room.snapshot(); change = room.edit(players[3], 201, room.revision(), GraphDocumentPatch.between(before, graph()), value -> null);
        check(change == null && room.snapshot().equals(before), "Rejected edits do not change canonical state or revision");
        check(room.cursor(players[0], "First", "", 4, 5, 0xFFFFFF, 0), "Cursors accept graph-space coordinates");
        check(!room.cursor(players[0], "First", "", 5, 6, 0xFFFFFF, 1), "Cursor traffic is bounded independently of edits");
        room.expireCursors(61); check(room.cursors().isEmpty(), "Expired cursors cannot remain visible");
        for(var player : players) room.leave(player); check(room.empty(), "All editor presence is released");
        System.out.println("Graph collaboration checks passed: " + checks + " assertions");
    }
}
