package com.rieno.gadgetsandgizmos.lib.control;

import com.rieno.gadgetsandgizmos.lib.script.PortableMedia;
import com.rieno.gadgetsandgizmos.lib.script.ScriptDirectoryStorage;
import com.rieno.gadgetsandgizmos.lib.script.ScriptMediaDirectories;
import net.minecraft.server.MinecraftServer;

import java.io.IOException;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

// Sample raw media files without waiting for disk scans or Lua filesystem locks on the game thread
public final class ComputeMediaUsage{
    private static final Map<MinecraftServer, Map<UUID, Entry>> SAMPLES = new WeakHashMap<>();
    private static final ThreadPoolExecutor WORKER = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(128), task -> { var thread = new Thread(task, "Compute media usage"); thread.setDaemon(true); return thread; });
    private ComputeMediaUsage(){}

    public record Sample(long used, boolean ready){}
    public record Totals(long ssd, long disk, boolean ready){}
    @FunctionalInterface interface Storage{ ScriptDirectoryStorage open() throws IOException; }

    public static Totals files(MinecraftServer server, Collection<? extends UpgradeModule> modules){
        long ssd = 0, disk = 0;
        boolean ready = true;
        var seen = new HashSet<UUID>();
        for(var module : modules) for(var inventory : module.inventories()) for(int slot = 0; slot < inventory.getSlots(); slot++){
            var stack = inventory.getStackInSlot(slot);
            if(!module.enabled() || !(stack.getItem() instanceof ComputeUpgradeItem item) || !item.media() || !item.enabled()) continue;
            UUID id = PortableMedia.id(stack);
            if(!seen.add(id)) continue;
            var sample = request(server, id, () -> PortableMedia.open(server, id, item.capacity(),
                    item.kind() == ComputeUpgradeItem.Kind.MINIDISK ? ScriptMediaDirectories.Kind.MINIDISK : ScriptMediaDirectories.Kind.SSD));
            if(item.kind() == ComputeUpgradeItem.Kind.MINIDISK) disk += sample.used();
            else ssd += sample.used();
            ready &= sample.ready();
        }
        return new Totals(ssd, disk, ready);
    }

    public static Sample internal(MinecraftServer server, UUID id, long capacity){
        return request(server, id, () -> PortableMedia.open(server, id, capacity, ScriptMediaDirectories.Kind.SSD));
    }

    public static Sample media(MinecraftServer server, UUID id, long capacity, boolean removable){
        return request(server, id, () -> PortableMedia.open(server, id, capacity,
                removable ? ScriptMediaDirectories.Kind.MINIDISK : ScriptMediaDirectories.Kind.SSD));
    }

    private static synchronized Sample request(MinecraftServer server, UUID id, Storage storage){
        var samples = SAMPLES.computeIfAbsent(server, ignored -> new HashMap<>());
        var entry = samples.computeIfAbsent(id, ignored -> new Entry());
        return poll(entry, server.getTickCount(), storage, WORKER);
    }

    static Sample poll(Entry entry, int tick, Storage storage, java.util.concurrent.Executor worker){
        if(!entry.pending && (entry.tick == Integer.MIN_VALUE || tick < entry.tick || tick - entry.tick >= 5)){
            entry.pending = true;
            entry.tick = tick;
            try{
                // Opening a known volume never waits on its storage lock again after the first sample
                if(entry.storage == null) entry.storage = storage.open();
                worker.execute(() -> {
                    try{ entry.sample = new Sample(entry.storage.used(), true); }
                    catch(IOException ignored){}
                    finally{ entry.pending = false; }
                });
            }catch(IOException | java.util.concurrent.RejectedExecutionException failure){ entry.pending = false; }
        }
        return entry.sample;
    }

    static final class Entry{
        private ScriptDirectoryStorage storage;
        private volatile Sample sample = new Sample(0, false);
        private volatile boolean pending;
        private int tick = Integer.MIN_VALUE;
    }
}
