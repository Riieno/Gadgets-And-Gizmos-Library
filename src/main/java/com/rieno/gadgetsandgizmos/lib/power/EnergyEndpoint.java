package com.rieno.gadgetsandgizmos.lib.power;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;

// Cache sided capabilities, including absent ports, with a bounded fallback for external providers
final class EnergyEndpoint{
    private final Level level;
    private final BlockPos pos;
    private final Direction side;
    private BlockCapabilityCache<IEnergyStorage, Direction> cache;
    private long created = Long.MIN_VALUE;

    EnergyEndpoint(Level level, BlockPos pos, Direction side){
        this.level = level;
        this.pos = pos.immutable();
        this.side = side;
    }

    IEnergyStorage storage(){
        if(!(level instanceof ServerLevel server)){
            return level.isLoaded(pos) ? level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, side) : null;
        }
        long tick = level.getGameTime();
        if(cache == null || tick < created || tick - created >= 100){
            cache = BlockCapabilityCache.create(Capabilities.EnergyStorage.BLOCK, server, pos, side);
            created = tick;
        }
        return cache.getCapability();
    }
}
