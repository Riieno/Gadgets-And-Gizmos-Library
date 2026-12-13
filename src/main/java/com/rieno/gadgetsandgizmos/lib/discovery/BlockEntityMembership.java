package com.rieno.gadgetsandgizmos.lib.discovery;

import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkEvent;
import java.util.Map;
import java.util.WeakHashMap;

// Discover loaded machines again only after native membership or block-state events
@EventBusSubscriber(modid = "gadgetsngizmos")
public final class BlockEntityMembership{
    private static final Map<Level, Long> REVISIONS = new WeakHashMap<>();
    private BlockEntityMembership(){}

    public static synchronized long revision(Level level){
        return level == null ? 0L : REVISIONS.computeIfAbsent(level, ignored -> 0L);
    }

    public static synchronized void changed(Level level){
        if(level != null && REVISIONS.containsKey(level)) REVISIONS.put(level, REVISIONS.get(level) + 1L);
    }

    @SubscribeEvent public static void loaded(ChunkEvent.Load event){
        if(event.getLevel() instanceof Level level) changed(level);
    }
    @SubscribeEvent public static void unloaded(ChunkEvent.Unload event){
        if(event.getLevel() instanceof Level level) changed(level);
    }
}
