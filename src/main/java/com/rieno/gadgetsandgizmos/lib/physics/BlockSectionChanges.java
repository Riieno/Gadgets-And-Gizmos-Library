package com.rieno.gadgetsandgizmos.lib.physics;

import net.minecraft.world.level.chunk.LevelChunkSection;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

// Deliver column edits from the same section hooks that invalidate collision geometry
public final class BlockSectionChanges{
    private static final Map<LevelChunkSection, List<WeakReference<Listener>>> LISTENERS = new WeakHashMap<>();
    private BlockSectionChanges(){}

    @FunctionalInterface public interface Listener{
        // Negative coordinates mean that the complete section was replaced
        void changed(int x, int z);
    }

    // The owner retains its listener; neither the source nor listener is kept alive by this registry
    public static AutoCloseable listen(LevelChunkSection section, Listener listener){
        var source = new WeakReference<>(section);
        var reference = new WeakReference<>(listener);
        synchronized(LISTENERS){ LISTENERS.computeIfAbsent(section, ignored -> new ArrayList<>()).add(reference); }
        return () -> {
            synchronized(LISTENERS){
                var entries = LISTENERS.get(source.get());
                if(entries != null) entries.remove(reference);
            }
        };
    }

    public static void changed(LevelChunkSection section, int x, int z){
        List<Listener> targets;
        synchronized(LISTENERS){
            var entries = LISTENERS.get(section);
            if(entries == null) return;
            entries.removeIf(reference -> reference.get() == null);
            targets = entries.stream().map(WeakReference::get).filter(java.util.Objects::nonNull).toList();
            if(entries.isEmpty()) LISTENERS.remove(section);
        }
        for(var listener : targets) listener.changed(x, z);
    }

    public static void replaced(LevelChunkSection section){ changed(section, -1, -1); }
}
