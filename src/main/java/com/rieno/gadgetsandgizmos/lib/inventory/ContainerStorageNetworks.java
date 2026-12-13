package com.rieno.gadgetsandgizmos.lib.inventory;

import com.rieno.gadgetsandgizmos.lib.access.WorldAccessPolicy;
import com.rieno.gadgetsandgizmos.lib.physics.SableLevelApi;
import com.rieno.gadgetsandgizmos.lib.worker.WorkerOrchestrator;
import com.rieno.gadgetsandgizmos.lib.worker.WorkerContainerAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.UUID;
import java.util.function.Function;

// Resolve full loaded worker storage networks from any member without forcing chunks to load.
// Each server keeps one dimension-aware network topology until a link, load, unload or multiblock event invalidates it
public final class ContainerStorageNetworks{
    // Slow revalidation for changes no event reports, such as a third-party container placed at a linked position
    public static final int REVALIDATE_TICKS = 100;
    private static final Map<BlockEntity, Source> SOURCES = new WeakHashMap<>();
    private static final Map<MinecraftServer, Topology> TOPOLOGIES = new WeakHashMap<>();
    private static long revision;
    private ContainerStorageNetworks(){}

    // Call from the server tick of a block entity implementing WorkerOrchestrator
    public static void track(BlockEntity source){
        if(source instanceof WorkerOrchestrator) track(source, entity -> ((WorkerOrchestrator)entity).linkedStorage());
    }

    // Supply a non-capturing adapter for other storage-network controller implementations
    public static void track(BlockEntity source, Function<BlockEntity, List<BlockEntity>> storage){
        track(source, storage, entity -> List.of());
    }

    // Allow loaded parent and child bodies supplied by the owning mod's physical assembly adapter
    public static void track(BlockEntity source, Function<BlockEntity, List<BlockEntity>> storage,
                             Function<BlockEntity, ? extends Collection<UUID>> relatedSubLevels){
        if(source != null && storage != null && relatedSubLevels != null
                && source.getLevel() != null && !source.getLevel().isClientSide){
            if(!SOURCES.containsKey(source)) invalidate();
            SOURCES.put(source, new Source(storage, relatedSubLevels));
        }
    }

    // Invalidate after changing explicit network links or when a member loads, unloads, is removed or reforms
    public static void invalidate(){ TOPOLOGIES.clear(); revision++; }

    // Stop tracking a removed or unloaded controller
    public static void untrack(BlockEntity source){
        if(source != null && SOURCES.remove(source) != null) invalidate();
    }
    public static long revision(){ return revision; }

    // Release controllers and cached storage when a server stops
    public static void clear(MinecraftServer server){
        SOURCES.keySet().removeIf(source -> source.getLevel() == null || source.getLevel().getServer() == server);
        TOPOLOGIES.remove(server);
        revision++;
    }

    // Automation inherits the explicit network's reach without requiring an online player or loading chunks
    public static List<BlockEntity> connected(BlockEntity selected){
        if(!available(selected)) return List.of();
        Topology topology = current(selected);
        if(topology == null) return List.of();
        return topology.components().getOrDefault(key(selected), List.of(root(selected))).stream()
                .filter(ContainerStorageNetworks::available).toList();
    }

    private static Topology current(BlockEntity selected){
        ServerLevel level = SableLevelApi.serverLevel(selected.getLevel());
        if(level == null) return null;
        Topology res = TOPOLOGIES.get(level.getServer());
        long time = level.getServer().getTickCount();
        if(res == null || res.revision() != revision || time < res.tick() || time - res.tick() >= REVALIDATE_TICKS){
            res = topology(level);
            TOPOLOGIES.put(level.getServer(), res);
        }
        return res;
    }

    // Share capability discovery and indexed ports across all entries in the same network this tick
    static ContainerNetworkAccess.Routing routing(BlockEntity selected){
        if(!available(selected)) return null;
        Topology topology = current(selected);
        if(topology == null) return null;
        Key key = key(selected);
        var res = topology.routes().get(key);
        if(res != null) return res;
        List<BlockEntity> members = topology.components().getOrDefault(key, List.of(root(selected)));
        res = ContainerNetworkAccess.routing(members);
        for(BlockEntity member : members) topology.routes().put(key(member), res);
        return res;
    }

    private static Topology topology(ServerLevel level){
        Map<Key, List<BlockEntity>> components = new LinkedHashMap<>();
        Map<BlockEntity, List<BlockEntity>> networks = new LinkedHashMap<>();
        SOURCES.keySet().removeIf(source -> source == null || source.isRemoved());
        for(BlockEntity source : List.copyOf(SOURCES.keySet())){
            if(!available(source) || source.getLevel().getServer() != level.getServer()) continue;
            Map<Key, BlockEntity> merged = new LinkedHashMap<>();
            List<BlockEntity> linked = linkedStorage(source, SableLevelApi.serverLevel(source.getLevel()));
            networks.put(source, linked);
            for(BlockEntity target : linked){
                for(BlockEntity member : components.getOrDefault(key(target), List.of(root(target)))){
                    if(available(member)) merged.putIfAbsent(key(member), member);
                }
            }
            List<BlockEntity> network = List.copyOf(merged.values());
            for(Key member : merged.keySet()) components.put(member, network);
        }
        return new Topology(level.getServer().getTickCount(), revision, components, networks, new LinkedHashMap<>());
    }

    // Include overlapping linked networks while applying access checks to controllers and every container
    public static List<BlockEntity> connected(BlockEntity selected, ServerPlayer viewer){
        if(selected == null || selected.getLevel() == null || viewer == null) return List.of();
        Topology topology = current(selected);
        if(topology == null) return List.of();
        List<List<BlockEntity>> networks = new ArrayList<>();
        for(var network : topology.networks().entrySet()){
            if(!accessible(network.getKey(), viewer)) continue;
            networks.add(network.getValue().stream().filter(target -> accessible(target, viewer)).toList());
        }
        Map<Key, BlockEntity> connected = new LinkedHashMap<>();
        if(accessible(selected, viewer)) connected.put(key(selected), root(selected));
        boolean changed;
        do{
            changed = false;
            for(List<BlockEntity> network : networks){
                if(network.stream().noneMatch(target -> connected.containsKey(key(target)))) continue;
                for(BlockEntity target : network){
                    if(connected.putIfAbsent(key(target), target) == null) changed = true;
                }
            }
        }while(changed);
        return List.copyOf(connected.values());
    }

    // Keep physical assembly boundaries intact before merging overlapping storage links
    private static List<BlockEntity> linkedStorage(BlockEntity source, ServerLevel level){
        Source adapter = SOURCES.get(source);
        UUID sourceId = SableLevelApi.containingId(source);
        Set<UUID> related = null;
        List<BlockEntity> storage = new ArrayList<>();
        for(BlockEntity target : adapter.storage().apply(source)){
            if(!available(target) || target.getLevel().getServer() != level.getServer()) continue;
            UUID targetId = SableLevelApi.containingId(target);
            if(SableLevelApi.serverLevel(target.getLevel()) != level){
                if(!com.rieno.gadgetsandgizmos.lib.control.DimensionalControlAccess.remoteStorageAllowed(source, sourceId, targetId)) continue;
                storage.add(root(target));
                continue;
            }
            if(!Objects.equals(sourceId, targetId)){
                if(sourceId == null || targetId == null) continue;
                if(related == null){
                    Collection<UUID> ids = adapter.relatedSubLevels().apply(source);
                    related = ids == null ? Set.of() : ids.stream().filter(Objects::nonNull).collect(java.util.stream.Collectors.toSet());
                }
                if(!related.contains(targetId)) continue;
            }
            storage.add(root(target));
        }
        return List.copyOf(storage);
    }

    private static boolean accessible(BlockEntity target, ServerPlayer viewer){
        return available(target)
                && WorldAccessPolicy.canAccessLocal(viewer, SableLevelApi.serverLevel(target.getLevel()),
                SableLevelApi.containingId(target), target.getBlockPos());
    }

    private static Key key(BlockEntity target){
        return new Key(SableLevelApi.serverLevel(target.getLevel()), SableLevelApi.containingId(target),
                ContainerStorageIdentity.position(target.getLevel(), target.getBlockPos()));
    }

    private static BlockEntity root(BlockEntity target){
        var pos = ContainerStorageIdentity.position(target.getLevel(), target.getBlockPos());
        if(!WorkerContainerAccess.isLoaded(target.getLevel(), pos)) return target;
        var root = com.rieno.gadgetsandgizmos.lib.access.LoadedBlockEntities.get(target.getLevel(), pos);
        return root == null ? target : root;
    }

    private static boolean available(BlockEntity target){
        return target != null && !target.isRemoved() && target.getLevel() != null && !target.getLevel().isClientSide
                && WorkerContainerAccess.isLoaded(target.getLevel(), target.getBlockPos());
    }

    private record Key(ServerLevel level, UUID subLevelId, BlockPos pos){}
    private record Source(Function<BlockEntity, List<BlockEntity>> storage,
                          Function<BlockEntity, ? extends Collection<UUID>> relatedSubLevels){}
    private record Topology(long tick, long revision, Map<Key, List<BlockEntity>> components,
                            Map<BlockEntity, List<BlockEntity>> networks,
                            Map<Key, ContainerNetworkAccess.Routing> routes){}
}
