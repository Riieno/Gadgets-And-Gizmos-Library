package com.rieno.gadgetsandgizmos.lib.control;

import com.rieno.gadgetsandgizmos.lib.inventory.ContainerStorageNetworks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

// Pay for installed links once per physical cluster, independently of its number of ACC consumers
public final class ComputeDimensionalLinks{
    public static final int ENERGY_PER_TICK = 500;
    public interface Source extends UpgradeModule{
        IEnergyStorage dimensionalLinkEnergy();
        default int dimensionalLinkEnergyPerTick(){ return ENERGY_PER_TICK; }
        default boolean dimensionalLinkAvailable(){ return true; }
        default void dimensionalLinkDemand(int cost, List<? extends Source> cluster){}
        default void dimensionalLinkChanged(boolean active){}
    }
    private static final Map<Source, State> SOURCES = new WeakHashMap<>();
    private static boolean registered;
    private static long revision;
    private ComputeDimensionalLinks(){}

    public static synchronized void track(Source source){
        SOURCES.computeIfAbsent(source, ignored -> new State());
        if(!registered){ NeoForge.EVENT_BUS.addListener(ComputeDimensionalLinks::tick); registered = true; }
    }
    public static synchronized boolean active(Collection<? extends UpgradeModule> modules){
        return modules.stream().anyMatch(module -> module instanceof Source source && active(source));
    }
    public static synchronized boolean active(Source source){
        State state = SOURCES.get(source);
        return source.enabled() && source.dimensionalLinkAvailable() && state != null && state.active && installedInCluster(source);
    }
    private static boolean installedInCluster(Source source){
        // Inventory callbacks revoke the lease immediately, before the next power tick
        return source instanceof BlockEntity entity && !entity.isRemoved() && entity.getLevel() instanceof ServerLevel level
                && level.isLoaded(entity.getBlockPos()) && UpgradeModuleConnections.find(level, entity.getBlockPos()) == source;
    }
    public static synchronized long revision(){ return revision; }
    // Capability discovery may accept power at any loaded member of a linked cluster
    public static synchronized boolean installedCluster(Source source){
        if(installed(source) > 0) return true;
        if(!(source instanceof BlockEntity entity) || entity.getLevel() == null) return false;
        for(var pos : source.multiblock().members()){
            var member = UpgradeModuleConnections.find(entity.getLevel(), pos);
            if(member instanceof Source module && installed(module) > 0) return true;
        }
        return false;
    }
    public static synchronized int installed(Source source){
        State state = SOURCES.computeIfAbsent(source, ignored -> new State());
        long next = source.inventoryRevision();
        if(next == Long.MIN_VALUE || next != state.inventoryRevision){
            state.count = 0;
            for(var inventory : source.inventories()) if(inventory.getSlots() > 4
                    && inventory.getStackInSlot(4).getItem() instanceof DimensionalLinkUpgrade item && item.enabled()) state.count++;
            state.inventoryRevision = next;
        }
        return state.count;
    }
    public static synchronized void invalidate(Source source){
        State state = SOURCES.get(source);
        if(state != null){
            state.inventoryRevision = Long.MIN_VALUE;
            for(var reference : state.cluster){
                Source member = reference.get();
                if(member != null) publish(member, SOURCES.get(member), false);
            }
            publish(source, state, false);
        }
        ContainerStorageNetworks.invalidate();
    }
    // Revoke a departing member without synchronizing it back into an unloading chunk
    public static synchronized void untrack(Source source){
        State state = SOURCES.remove(source);
        if(state == null) return;
        if(state.active){ revision++; ContainerStorageNetworks.invalidate(); }
        for(var reference : state.cluster){
            Source member = reference.get();
            if(member != null && member != source) publish(member, SOURCES.get(member), false);
        }
    }
    private static synchronized void tick(ServerTickEvent.Pre event){
        Set<Source> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        for(Source source : List.copyOf(SOURCES.keySet())){
            if(!(source instanceof BlockEntity entity) || !(entity.getLevel() instanceof ServerLevel level)
                    || level.getServer() != event.getServer()) continue;
            if(!installedInCluster(source)){ publish(source, SOURCES.get(source), false); continue; }
            if(visited.contains(source) || installed(source) == 0 && !SOURCES.get(source).active && SOURCES.get(source).demand == 0) continue;
            var cluster = new ArrayList<Source>();
            for(var pos : source.multiblock().members()){
                var member = UpgradeModuleConnections.find(level, pos);
                if(member instanceof Source module && installedInCluster(module) && visited.add(module)) cluster.add(module);
            }
            step(cluster);
        }
    }
    // Simulate every extraction first; an underpowered cluster pays nothing and grants no access
    public static synchronized void step(List<? extends Source> cluster){
        long count = cluster.stream().mapToLong(ComputeDimensionalLinks::installed).sum();
        int cost = (int)Math.min(Integer.MAX_VALUE, cluster.stream().mapToLong(module ->
                (long)installed(module) * Math.max(0, module.dimensionalLinkEnergyPerTick())).sum());
        for(Source module : cluster){
            State state = SOURCES.computeIfAbsent(module, ignored -> new State());
            boolean changed = state.cluster.size() != cluster.size() || java.util.stream.IntStream.range(0, cluster.size())
                    .anyMatch(index -> state.cluster.get(index).get() != cluster.get(index));
            if(changed) state.cluster = cluster.stream().map(member -> new java.lang.ref.WeakReference<Source>(member)).toList();
            int demand = module == cluster.getFirst() ? cost : 0;
            if(changed || state.demand != demand){
                state.demand = demand;
                module.dimensionalLinkDemand(demand, cluster);
            }
        }
        long available = cluster.stream().mapToLong(module -> module.dimensionalLinkEnergy().extractEnergy(cost, true)).sum();
        boolean powered = count > 0 && available >= cost && cluster.stream().allMatch(Source::dimensionalLinkAvailable);
        int left = powered ? cost : 0;
        for(Source module : cluster){
            left -= module.dimensionalLinkEnergy().extractEnergy(left, false);
            publish(module, SOURCES.computeIfAbsent(module, ignored -> new State()), powered);
        }
    }
    private static void publish(Source source, State state, boolean active){
        if(state == null || state.active == active) return;
        state.active = active; revision++;
        ContainerStorageNetworks.invalidate(); source.dimensionalLinkChanged(active);
    }
    private static final class State{
        long inventoryRevision = Long.MIN_VALUE;
        int count, demand;
        boolean active;
        List<java.lang.ref.WeakReference<Source>> cluster = List.of();
    }
}
