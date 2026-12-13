package com.rieno.gadgetsandgizmos.lib.geometry;

import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

// Let local visual variants supply selection shapes without changing server collision.
public final class BlockOutlineShapes{
    private static final Map<Block, Function<BlockState, VoxelShape>> SOURCES = new ConcurrentHashMap<>();
    private BlockOutlineShapes(){}
    public static void register(Block block, Function<BlockState, VoxelShape> source){
        if(SOURCES.putIfAbsent(java.util.Objects.requireNonNull(block), java.util.Objects.requireNonNull(source)) != null)
            throw new IllegalArgumentException("Outline shape already registered: " + block);
    }
    public static VoxelShape resolve(BlockState state, BlockGetter level, VoxelShape fallback){
        if(!(level instanceof Level world) || !world.isClientSide) return fallback;
        var source = SOURCES.get(state.getBlock());
        var shape = source == null ? null : source.apply(state);
        return shape == null ? fallback : shape;
    }
}
