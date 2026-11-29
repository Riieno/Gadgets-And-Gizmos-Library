package com.rieno.gadgetsandgizmos.lib.script;

import java.io.IOException;

// Report a volume's quota independently of its backing store
public interface ScriptStorageCapacity{
    long capacity();
    long used() throws IOException;
    default long freeSpace() throws IOException{ return Math.max(0, capacity() - used()); }
    static ScriptStorageCapacity of(ScriptFileStorage storage, String path) throws IOException{
        if(storage.location(path).volume() instanceof ScriptStorageCapacity disk) return disk;
        throw new IOException("No data disk is present");
    }
}
