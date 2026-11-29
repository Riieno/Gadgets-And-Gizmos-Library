package com.rieno.gadgetsandgizmos.lib.compat.computercraft;

import com.rieno.gadgetsandgizmos.lib.control.ComputeResources;
import dan200.computercraft.core.filesystem.FileSystem;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

// Snapshot physical connections on the game thread and mount them from the native computer thread
public final class ComputerCraftMediaVolumes{
    private record Mounted(UUID id, List<Object> signature, AtomicBoolean active, PortableMediaMount mount){}
    private Map<String, Mounted> desired = Map.of(), applied = Map.of();
    private FileSystem filesystem;
    public void update(List<ComputeResources.Volume> volumes) throws IOException{
        Map<String, Mounted> next = new LinkedHashMap<>();
        for(var volume : volumes){
            String path = ComputeResources.mountPath(volumes, volume);
            var previous = desired.get(path);
            var signature = PortableMediaMount.signature(volume.storage());
            if(previous != null && previous.id().equals(volume.id()) && previous.signature().equals(signature)){ next.put(path, previous); continue; }
            var active = new AtomicBoolean(true);
            next.put(path, new Mounted(volume.id(), signature, active, PortableMediaMount.connected(volume.storage(), active::get)));
        }
        desired.forEach((path, mounted) -> { if(next.get(path) != mounted) mounted.active().set(false); });
        desired = Map.copyOf(next);
    }
    public void apply(FileSystem files) throws IOException{
        if(files == null) return;
        if(filesystem != files){ filesystem = files; applied = Map.of(); }
        for(var entry : applied.entrySet()) if(desired.get(entry.getKey()) != entry.getValue()) files.unmount(entry.getKey());
        try{
            for(var entry : desired.entrySet()) if(applied.get(entry.getKey()) != entry.getValue())
                files.mountWritable(entry.getValue().id().toString(), entry.getKey(), entry.getValue().mount());
        }catch(dan200.computercraft.core.filesystem.FileSystemException ex){ throw new IOException(ex.getMessage(), ex); }
        applied = desired;
    }
    public void disconnect(){ desired.values().forEach(mounted -> mounted.active().set(false)); desired = Map.of(); }
    public void close(){ disconnect(); applied = Map.of(); filesystem = null; }
}
