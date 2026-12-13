package com.rieno.gadgetsandgizmos.lib.probe;

import net.minecraft.world.level.block.entity.BlockEntity;
import java.util.Map;
import java.util.WeakHashMap;

// Track dirty events only for machines whose live data has a consumer
public final class BlockEntityDataChanges{
    private static final Map<BlockEntity, Long> REVISIONS = new WeakHashMap<>();
    private BlockEntityDataChanges(){}

    public static synchronized long revision(BlockEntity target){
        return target == null ? 0L : REVISIONS.computeIfAbsent(target, ignored -> 0L);
    }

    public static synchronized void changed(BlockEntity target){
        var revision = REVISIONS.get(target);
        if(revision != null) REVISIONS.put(target, revision + 1L);
    }
}
