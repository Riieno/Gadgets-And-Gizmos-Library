package com.rieno.gadgetsandgizmos.lib.control;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

// Share pooled module hardware between every controller connected to the same upgrade modules
public final class ComputeResourcePool{
/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        CONSTANTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

    // Consumers that stop publishing for this many ticks no longer hold pooled hardware
    public static final int STALE_TICKS = 40;
    private static final Map<Object, Entry> CONSUMERS = new WeakHashMap<>();

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        FUNCTIONS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

    private ComputeResourcePool(){}

    // Record a consumer's demand and its own built-in hardware against the modules it is connected to
    public static synchronized void publish(MinecraftServer server, Object consumer, Collection<? extends UpgradeModule> modules,
            ComputeBudget.Resources demand, ComputeBudget.Resources builtIn){
        Set<UpgradeModule> members = Collections.newSetFromMap(new IdentityHashMap<>());
        members.addAll(modules);
        CONSUMERS.put(consumer, new Entry(server, members, demand, builtIn, server.getTickCount()));
    }

    public static synchronized void remove(Object consumer){ CONSUMERS.remove(consumer); }

    // Sum the overflow other live consumers draw from any module this consumer shares with them
    public static synchronized ComputeBudget.Resources shared(MinecraftServer server, Object consumer,
            Collection<? extends UpgradeModule> modules){
        if(modules.isEmpty()) return ComputeBudget.Resources.ZERO;
        ComputeBudget.Resources total = ComputeBudget.Resources.ZERO;
        int tick = server.getTickCount();
        var stale = new java.util.ArrayList<Object>();
        for(var pair : CONSUMERS.entrySet()){
            if(pair.getKey() == consumer) continue;
            Entry entry = pair.getValue();
            if(entry.server != server || tick - entry.tick > STALE_TICKS || tick < entry.tick || removed(pair.getKey())){
                stale.add(pair.getKey());
                continue;
            }
            if(modules.stream().noneMatch(entry.modules::contains)) continue;
            total = total.plus(entry.demand.overflow(entry.builtIn));
        }
        stale.forEach(CONSUMERS::remove);
        return total;
    }

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        HELPERS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

    private static boolean removed(Object consumer){ return consumer instanceof BlockEntity entity && entity.isRemoved(); }

    private record Entry(MinecraftServer server, Set<UpgradeModule> modules, ComputeBudget.Resources demand,
            ComputeBudget.Resources builtIn, int tick){}
}
