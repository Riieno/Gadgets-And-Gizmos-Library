package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

// Read a physical source independently of neighbouring power and controller writes
public final class BlockRedstoneSignals{
    private static final java.util.Map<ResourceLocation, java.util.function.Function<BlockEntity, Integer>> READERS = new java.util.LinkedHashMap<>();
    private BlockRedstoneSignals(){}

    // Return null from an optional reader when it does not own the target
    public static void register(ResourceLocation id, java.util.function.Function<BlockEntity, Integer> reader){
        if(READERS.putIfAbsent(java.util.Objects.requireNonNull(id), java.util.Objects.requireNonNull(reader)) != null)
            throw new IllegalArgumentException("Redstone reader is already registered: " + id);
    }

    // Sample incoming power from one neighbour or the strongest surrounding source
    public static int readNeighbours(Level level, BlockPos pos, @Nullable Direction face){
        int signal = 0;
        for(Direction side : Direction.values()){
            if(face != null && side != face) continue;
            signal = Math.max(signal, read(level, pos.relative(side), side.getOpposite()));
        }
        return signal;
    }

    // Read an outward face, or the strongest output when no face is selected
    public static int read(Level level, BlockPos pos, @Nullable Direction face){
        if(level == null || pos == null || !level.isLoaded(pos)) return 0;
        BlockState state = level.getBlockState(pos);
        BlockEntity target = level.getBlockEntity(pos);
        if(target != null) for(var reader : READERS.values()){
            Integer signal = reader.apply(target);
            if(signal != null) return Mth.clamp(signal, 0, 15);
        }
        if(face != null) return readFace(level, pos, state, face);
        int signal = 0;
        for(Direction side : Direction.values()) signal = Math.max(signal, readFace(level, pos, state, side));
        return signal;
    }

    // Minecraft queries the neighbour in the direction opposite its outward face
    public static int readFace(Level level, BlockPos pos, BlockState state, Direction face){
        Direction query = outputFace(face);
        return ReceiverSignalScope.sampleSources(() -> Mth.clamp(Math.max(state.getSignal(level, pos, query),
                state.getDirectSignal(level, pos, query)), 0, 15));
    }

    // Convert Minecraft's neighbour query direction to the source's outward face
    public static Direction outputFace(Direction query){ return query.getOpposite(); }

}
