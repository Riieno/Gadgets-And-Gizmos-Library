package com.rieno.gadgetsandgizmos.lib.graph;

import com.rieno.gadgetsandgizmos.lib.nbt.TextTagAccess;
import net.minecraft.nbt.CompoundTag;

// Share owned value snapshots and detach only when a caller requests mutable NBT
public final class GraphValuePayload{
    private Snapshot snapshot;
    private CompoundTag mutable;

    private GraphValuePayload(Snapshot snapshot){ this.snapshot = snapshot; }

    public static GraphValuePayload capture(CompoundTag tag){
        return new GraphValuePayload(new Snapshot(tag == null ? new CompoundTag() : tag.copy(), null));
    }

    // Keep text in its native form until serialization actually needs NBT
    public static GraphValuePayload text(String text){
        return new GraphValuePayload(new Snapshot(null, text == null ? "" : text));
    }

    public GraphValuePayload copy(){
        return mutable == null ? new GraphValuePayload(snapshot) : capture(mutable);
    }

    // The returned tag is borrowed read-only; use mutableTag or copyTag before editing it
    public CompoundTag readTag(){ return mutable == null ? snapshot.tag() : mutable; }

    public CompoundTag mutableTag(){
        if(mutable == null){ mutable = snapshot.tag().copy(); snapshot = null; }
        return mutable;
    }

    public CompoundTag copyTag(){ return readTag().copy(); }
    public boolean mutable(){ return mutable != null; }

    public String text(){
        if(mutable != null) return TextTagAccess.get(mutable, "Value");
        String text = snapshot.text;
        if(text == null){ text = TextTagAccess.get(snapshot.tag(), "Value"); snapshot.text = text; }
        return text;
    }

    public int sizeInBytes(){
        if(mutable != null) return mutable.sizeInBytes();
        if(snapshot.bytes < 0) snapshot.bytes = snapshot.tag().sizeInBytes();
        return snapshot.bytes;
    }

    @Override public int hashCode(){
        if(mutable != null) return mutable.hashCode();
        if(!snapshot.hashed){ snapshot.hash = snapshot.tag().hashCode(); snapshot.hashed = true; }
        return snapshot.hash;
    }

    @Override public boolean equals(Object other){
        if(this == other) return true;
        if(!(other instanceof GraphValuePayload value)) return false;
        if(mutable == null && value.mutable == null && snapshot == value.snapshot) return true;
        return hashCode() == value.hashCode() && readTag().equals(value.readTag());
    }

    private static final class Snapshot{
        private volatile CompoundTag tag;
        private volatile String text;
        private volatile int bytes = -1, hash;
        private volatile boolean hashed;
        private Snapshot(CompoundTag tag, String text){ this.tag = tag; this.text = text; }
        private CompoundTag tag(){
            CompoundTag current = tag;
            if(current != null) return current;
            synchronized(this){
                if(tag == null){
                    CompoundTag encoded = new CompoundTag();
                    TextTagAccess.put(encoded, "Value", text);
                    tag = encoded;
                }
                return tag;
            }
        }
    }
}
