package com.rieno.gadgetsandgizmos.lib.block;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import java.util.Objects;

// Preserve optional machinery lifecycle when a generic controller changes block state
public final class BlockStateUpdates{
    private static volatile Setter setter = Level::setBlock;
    private static ResourceLocation owner;
    private BlockStateUpdates(){}
    public static synchronized void register(ResourceLocation id, Setter provider){
        Objects.requireNonNull(id); Objects.requireNonNull(provider);
        if(owner != null) throw new IllegalStateException("Block state updates are already supplied by " + owner);
        owner = id; setter = provider;
    }
    public static boolean set(Level level, BlockPos pos, BlockState state, int flags){ return setter.set(level, pos, state, flags); }
    @FunctionalInterface public interface Setter{
        boolean set(Level level, BlockPos pos, BlockState state, int flags);
    }
}
