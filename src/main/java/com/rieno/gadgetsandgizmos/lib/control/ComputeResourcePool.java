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

    // Record logical module addresses so recreating an embedded preview does not lose shared usage
    public static synchronized void publish(MinecraftServer server, Object consumer, Collection<? extends UpgradeModule> modules,
            ComputeBudget.Resources demand, ComputeBudget.Resources builtIn){
        publish(server, server.getTickCount(), consumer, modules, demand, builtIn);
    }

    static synchronized void publish(Object scope, int tick, Object consumer, Collection<? extends UpgradeModule> modules,
            ComputeBudget.Resources demand, ComputeBudget.Resources builtIn){
        Map<Object, ComputeBudget.Resources> members = new java.util.LinkedHashMap<>();
        for(var module : modules) members.put(moduleKey(module), ComputeOverclocking.capacity(java.util.List.of(module)));
        publish(scope, tick, consumer, members, demand, builtIn);
    }

    static synchronized void publish(Object scope, int tick, Object consumer, Map<Object, ComputeBudget.Resources> members,
            ComputeBudget.Resources demand, ComputeBudget.Resources builtIn){
        CONSUMERS.put(consumer, new Entry(new java.lang.ref.WeakReference<>(scope), Map.copyOf(members), demand, builtIn, tick));
    }

    public static synchronized void remove(Object consumer){ CONSUMERS.remove(consumer); ComputeExecution.remove(consumer); }

    public static synchronized ComputeBudget.Resources shared(MinecraftServer server, Object consumer,
            Collection<? extends UpgradeModule> modules){
        return usage(server, server.getTickCount(), consumer, modules).used();
    }

    public static synchronized Usage usage(MinecraftServer server, Collection<? extends UpgradeModule> modules){
        return usage(server, server.getTickCount(), null, modules);
    }

    static synchronized Usage usage(Object scope, int tick, Object excluded, Collection<? extends UpgradeModule> modules){
        Set<Object> members = new java.util.HashSet<>();
        for(var module : modules) members.add(moduleKey(module));
        return usage(scope, tick, excluded, members);
    }

    static synchronized Usage usage(Object scope, int tick, Object excluded, Set<Object> members){
        var used = ComputeBudget.Resources.ZERO;
        var demand = ComputeBudget.Resources.ZERO;
        long executed = 0;
        int consumers = 0;
        var stale = new java.util.ArrayList<Object>();
        for(var pair : CONSUMERS.entrySet()){
            Entry entry = pair.getValue();
            if(entry.scope().get() == null || entry.scope().get() == scope && (tick - entry.tick() > STALE_TICKS
                    || tick < entry.tick() || removed(pair.getKey()))){ stale.add(pair.getKey()); continue; }
            if(pair.getKey() == excluded || entry.scope().get() != scope) continue;
            var overlap = ComputeBudget.Resources.ZERO;
            var installed = ComputeBudget.Resources.ZERO;
            boolean matches = false;
            for(var member : entry.modules().entrySet()){
                installed = installed.plus(member.getValue());
                if(members.contains(member.getKey())){ matches = true; overlap = overlap.plus(member.getValue()); }
            }
            if(!matches) continue;
            consumers++;
            used = used.plus(share(entry.demand().overflow(entry.builtIn()), overlap, installed));
            demand = demand.plus(share(entry.demand(), overlap, installed));
            long work = Math.max(0, ComputeExecution.load(scope, tick, pair.getKey()) - entry.builtIn().cpuNanos());
            executed = SimulatedComputeProfiler.add(executed, share(work, overlap.cpuNanos(), installed.cpuNanos()));
        }
        stale.forEach(CONSUMERS::remove);
        return new Usage(used, demand, consumers, executed);
    }

    private static ComputeBudget.Resources share(ComputeBudget.Resources demand, ComputeBudget.Resources part, ComputeBudget.Resources total){
        return new ComputeBudget.Resources(share(demand.cpuNanos(), part.cpuNanos(), total.cpuNanos()),
                share(demand.ramBytes(), part.ramBytes(), total.ramBytes()), share(demand.ssdBytes(), part.ssdBytes(), total.ssdBytes()));
    }
    private static long share(long demand, long part, long total){
        return total <= 0 ? 0 : Math.round(Math.max(0, demand) * Math.min(1, part / (double)total));
    }
    private static Object moduleKey(UpgradeModule module){
        if(!(module instanceof BlockEntity entity) || entity.getLevel() == null) return module;
        return new ModuleAddress(entity.getLevel().dimension().location(),
                com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces.containingId(entity), entity.getBlockPos().immutable());
    }
    public record Usage(ComputeBudget.Resources used, ComputeBudget.Resources demand, int consumers, long executedCpuNanos){
        public Usage(ComputeBudget.Resources used, ComputeBudget.Resources demand, int consumers){ this(used, demand, consumers, 0); }
    }
    private record ModuleAddress(net.minecraft.resources.ResourceLocation dimension, java.util.UUID body, net.minecraft.core.BlockPos pos){}

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        HELPERS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

    private static boolean removed(Object consumer){ return consumer instanceof BlockEntity entity && entity.isRemoved(); }

    private record Entry(java.lang.ref.WeakReference<Object> scope, Map<Object, ComputeBudget.Resources> modules,
            ComputeBudget.Resources demand, ComputeBudget.Resources builtIn, int tick){}
}
