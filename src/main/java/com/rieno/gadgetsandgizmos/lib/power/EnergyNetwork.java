package com.rieno.gadgetsandgizmos.lib.power;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

// Share loaded conductor topology between passive ticks, simulations and real transfers
public final class EnergyNetwork{
    private static final Map<Level, Map<Connections, Map<BlockPos, EnergyNetwork>>> NETWORKS = new WeakHashMap<>();
    private static final Direction[] FACES = Direction.values();
    private final Level level;
    private final Set<BlockPos> positions = new HashSet<>();
    private final List<Port> ports = new ArrayList<>();
    private final Map<Entry, EnergyEndpoint> pushers = new HashMap<>();
    private final long created;
    private long passiveTick = Long.MIN_VALUE;
    private boolean valid = true, routing;

    // Keep one stable adapter instance per conductor family; implementations only describe block connections
    public interface Connections{
        boolean conductor(BlockState state);
        boolean connected(BlockState state, Direction side);
    }

    private EnergyNetwork(Level level, BlockPos origin, Connections connections){
        this.level = level;
        created = level.getGameTime();
        ArrayDeque<BlockPos> pending = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        Set<Entry> endpoints = new HashSet<>();
        pending.add(origin.immutable());
        while(!pending.isEmpty()){
            BlockPos pos = pending.removeFirst();
            if(!visited.add(pos) || !level.isLoaded(pos)) continue;
            BlockState state = level.getBlockState(pos);
            if(!connections.conductor(state)) continue;
            positions.add(pos);
            for(Direction face : FACES){
                if(!connections.connected(state, face)) continue;
                BlockPos next = pos.relative(face);
                if(!level.isLoaded(next)) continue;
                if(connections.conductor(level.getBlockState(next))){ pending.add(next); continue; }
                Entry key = new Entry(next, face.getOpposite());
                if(endpoints.add(key)) ports.add(new Port(pos, face, new EnergyEndpoint(level, next, face.getOpposite())));
            }
        }
    }

    public static EnergyNetwork get(Level level, BlockPos origin, Connections connections){
        Map<BlockPos, EnergyNetwork> family = NETWORKS.computeIfAbsent(level, key -> new IdentityHashMap<>())
                .computeIfAbsent(connections, key -> new HashMap<>());
        EnergyNetwork network = family.get(origin);
        long time = level.getGameTime();
        if(network != null && network.valid && time >= network.created && time - network.created < 100) return network;
        if(network != null){
            network.valid = false;
            for(BlockPos pos : network.positions) family.remove(pos, network);
        }
        network = new EnergyNetwork(level, origin, connections);
        for(BlockPos pos : network.positions) family.put(pos, network);
        return network;
    }

    // Invalidate both sides of a changed conductor or endpoint without inspecting or loading the world
    public static void invalidate(Level level, BlockPos pos){
        var families = NETWORKS.get(level);
        if(families == null) return;
        for(var family : families.values()){
            EnergyNetwork network = family.get(pos);
            if(network != null) network.valid = false;
            for(Direction face : FACES){
                network = family.get(pos.relative(face));
                if(network != null) network.valid = false;
            }
        }
    }

    public static void invalidate(Level level){
        var families = NETWORKS.remove(level);
        if(families != null) for(var family : families.values()) for(var network : family.values()) network.valid = false;
    }
    public static void clear(){
        for(var families : NETWORKS.values()) for(var family : families.values()) for(var network : family.values()) network.valid = false;
        NETWORKS.clear();
    }

    // Every conductor may call this; only one passive transfer runs for each network and game tick
    public long tick(){
        long time = level.getGameTime();
        if(level.isClientSide || !valid || routing || passiveTick == time) return 0;
        passiveTick = time;
        routing = true;
        try{
            return EnergyTransfer.route(endpoints(null, null, true), endpoints(null, null, false));
        }finally{ routing = false; }
    }

    public int receive(BlockPos origin, Direction sourceSide, int amount, boolean simulate){
        if(level.isClientSide || !valid || routing || amount <= 0) return 0;
        routing = true;
        try{
            IEnergyStorage source = sourceSide == null ? null : pushers.computeIfAbsent(new Entry(origin.immutable(), sourceSide),
                    key -> new EnergyEndpoint(level, key.pos().relative(key.side()), key.side().getOpposite())).storage();
            int remaining = amount;
            for(IEnergyStorage target : endpoints(origin, sourceSide, false)){
                if(!valid) break;
                if(source != null && !EnergyTransfer.canRoute(source, target)) continue;
                int moved = target.receiveEnergy(remaining, simulate);
                remaining -= Math.clamp(moved, 0, remaining);
                if(remaining == 0) break;
            }
            return amount - remaining;
        }finally{ routing = false; }
    }

    private List<IEnergyStorage> endpoints(BlockPos origin, Direction excluded, boolean extract){
        List<IEnergyStorage> result = new ArrayList<>();
        Set<IEnergyStorage> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for(Port port : ports){
            if(port.cable().equals(origin) && port.side() == excluded) continue;
            IEnergyStorage storage = port.endpoint().storage();
            if(storage != null && (extract ? storage.canExtract() : storage.canReceive()) && seen.add(storage)) result.add(storage);
        }
        return result;
    }

    private record Entry(BlockPos pos, Direction side){}
    private record Port(BlockPos cable, Direction side, EnergyEndpoint endpoint){}
}
