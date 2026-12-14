package com.rieno.gadgetsandgizmos.lib.geometry;

import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

// Share a client's selected screen geometry between display rendering and ray projection.
public final class BlockScreenSurfaces{
    private static final Map<Block, Function<BlockState, PlanarSurface>> SOURCES = new ConcurrentHashMap<>();
    private BlockScreenSurfaces(){}

    public static void register(Block block, Function<BlockState, PlanarSurface> source){
        if(SOURCES.putIfAbsent(Objects.requireNonNull(block), Objects.requireNonNull(source)) != null)
            throw new IllegalArgumentException("Screen surface already registered: " + block);
    }

    public static PlanarSurface resolve(BlockState state, BlockGetter level, PlanarSurface fallback){
        if(!(level instanceof Level world) || !world.isClientSide) return fallback;
        var source = SOURCES.get(state.getBlock());
        var surface = source == null ? null : source.apply(state);
        return surface == null ? fallback : surface;
    }
}
