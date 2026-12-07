package com.rieno.gadgetsandgizmos.lib.client.graph;

import com.rieno.gadgetsandgizmos.lib.graph.GraphCollaborationReplica;
import com.rieno.gadgetsandgizmos.lib.graph.edit.GraphDocumentPatch;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.*;

import java.util.*;
import java.util.function.DoubleUnaryOperator;

/** Client collaboration state independent of the owning editor's document model, screen and transport. */
public final class GraphCollaborationEditor{
    public interface Host{
        CompoundTag document();
        CompoundTag initialDocument();
        void apply(CompoundTag document);
        void send(CompoundTag message);
        void rejected();
        void disabled();
        UUID player();
    }
    private final Host host;
    private final Set<String> localFields;
    private GraphCollaborationReplica replica;
    private ListTag presence = new ListTag();
    private List<Presence> visiblePresence = List.of();
    private record Presence(UUID player, String name, String scope, double x, double y, int color){}
    private final ArrayDeque<Runnable> afterAcknowledged = new ArrayDeque<>();
    private int ticks;
    private long cursorFrames;
    private String scope = "", sentScope = "";
    private double x = Double.NaN, y = Double.NaN, sentX = Double.NaN, sentY = Double.NaN;

    public GraphCollaborationEditor(Host host, Set<String> localFields){ this.host = Objects.requireNonNull(host); this.localFields = Set.copyOf(localFields); }
    public void reset(){ replica = null; presence.clear(); visiblePresence = List.of(); afterAcknowledged.clear(); }
    public boolean active(){ return replica != null; }
    public boolean pending(){ return active() && replica.pending(); }
    public long revision(){ return active() ? replica.revision() : -1; }
    public long cursorFrames(){ return cursorFrames; }
    public ListTag presence(){ return presence.copy(); }
    public void capture(){ if(active()) replica.edit(host.document()); }
    public void afterAcknowledged(Runnable action){ afterAcknowledged.add(Objects.requireNonNull(action)); }

    public void cursor(String scope, double x, double y){
        if(scope == null || scope.length() > 256 || !Double.isFinite(x) || !Double.isFinite(y)) return;
        this.scope = scope; this.x = x; this.y = y;
    }

    public void tick(){
        if(!active()) return;
        capture();
        if(++ticks % 2 == 0){
            var command = replica.next();
            if(command != null){
                var message = new CompoundTag(); message.putString("Kind", "Edit"); message.putLong("Command", command.id());
                message.putLong("Base", command.base()); message.put("Delta", command.patch()); host.send(message);
            }
            if(Double.isFinite(x) && (!scope.equals(sentScope) || Double.isNaN(sentX) || Math.abs(x - sentX) > .25 || Math.abs(y - sentY) > .25 || ticks % 20 == 0)){
                sentScope = scope; sentX = x; sentY = y;
                var message = new CompoundTag(); message.putString("Kind", "Cursor"); message.putString("Scope", scope); message.putDouble("X", x); message.putDouble("Y", y); host.send(message);
            }
        }
        if(!pending() && !afterAcknowledged.isEmpty()) afterAcknowledged.removeFirst().run();
    }

    public void receive(CompoundTag message){
        if(!message.getBoolean("Enabled")){ reset(); host.disabled(); return; }
        long revision = message.getLong("Revision"); boolean changed = false;
        var edits = message.getList("Changes", Tag.TAG_COMPOUND);
        if(active() && !message.getBoolean("Full") && !message.contains("Rejected") && edits.isEmpty() && revision == replica.revision()){
            long acknowledged = message.getLong("Acknowledged");
            if(replica.awaitingAcknowledgement(acknowledged)){
                capture(); var before = replica.document(); replica.acknowledge(acknowledged);
                var next = replica.document(); if(!before.equals(next)) host.apply(next);
            }
            receivePresence(message); return;
        }
        if(!active()){
            if(!message.getBoolean("Full")) return;
            var baseline = message.getCompound("Document");
            var local = GraphDocumentPatch.between(host.initialDocument(), host.document(), localFields);
            replica = new GraphCollaborationReplica(baseline, revision, localFields);
            var desired = baseline.copy(); GraphDocumentPatch.apply(desired, local); replica.edit(desired); changed = true;
        }else{
            capture();
            if(message.contains("Rejected")){ replica.reject(message.getLong("Rejected")); host.rejected(); }
            if(message.getBoolean("Full")){
                replica.reset(message.getCompound("Document"), revision, message.getLong("Acknowledged")); changed = true;
            }else{
                for(int index = 0; index < edits.size(); index++){
                    var edit = edits.getCompound(index);
                    if(!replica.receive(edit.getLong("Base"), edit.getLong("Revision"), edit.getCompound("Delta"), -1)){
                        var request = new CompoundTag(); request.putString("Kind", "Resync"); host.send(request); return;
                    }
                    changed = true;
                }
                boolean awaiting = replica.pending();
                var beforeAcknowledged = awaiting ? replica.document() : null;
                replica.receive(replica.revision(), replica.revision(), new CompoundTag(), message.getLong("Acknowledged"));
                if(awaiting && !beforeAcknowledged.equals(replica.document())) changed = true;
            }
        }
        receivePresence(message);
        if(changed) host.apply(replica.document());
    }

    private void receivePresence(CompoundTag message){
        if(!message.contains("Presence", Tag.TAG_LIST)) return;
        presence = message.getList("Presence", Tag.TAG_COMPOUND).copy();
        var cursors = new ArrayList<Presence>(presence.size());
        for(int index = 0; index < presence.size(); index++){
            var cursor = presence.getCompound(index);
            if(cursor.hasUUID("Player")) cursors.add(new Presence(cursor.getUUID("Player"), cursor.getString("Name"), cursor.getString("Scope"),
                    cursor.getDouble("X"), cursor.getDouble("Y"), cursor.getInt("Color")));
        }
        visiblePresence = List.copyOf(cursors);
    }

    /** Draw only cached presence; the host supplies an independent overlay layer and viewport clipping. */
    public void render(GuiGraphics graphics, Font font, String scope, DoubleUnaryOperator screenX, DoubleUnaryOperator screenY){
        if(!active() || host.player() == null) return;
        for(var cursor : visiblePresence){
            if(cursor.player().equals(host.player()) || !scope.equals(cursor.scope())) continue;
            GraphCollaboratorCursor.render(graphics, font, cursor.name(), (int)screenX.applyAsDouble(cursor.x()), (int)screenY.applyAsDouble(cursor.y()), cursor.color()); cursorFrames++;
        }
    }
}
