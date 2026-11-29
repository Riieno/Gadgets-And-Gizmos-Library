package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.nbt.CompoundTag;
import java.util.LinkedHashMap;
import java.util.Map;

// Share linker previews regardless of which consumer's packet or menu supplied them
public final class ControllerLinkerSnapshots{
    private static final int LIMIT = 64;
    private static final Map<String, CompoundTag> SNAPSHOTS = new LinkedHashMap<>(32, .75F, true){
        @Override protected boolean removeEldestEntry(Map.Entry<String, CompoundTag> entry){ return size() > LIMIT; }
    };
    private ControllerLinkerSnapshots(){}

    public static synchronized void remember(String id, CompoundTag snapshot){ SNAPSHOTS.put(id, snapshot.copy()); }
    // Borrow immutable preview data until the caller finishes reading it on the client thread
    public static synchronized CompoundTag snapshot(String id){ return SNAPSHOTS.get(id); }
    public static synchronized void clear(){ SNAPSHOTS.clear(); }
}
