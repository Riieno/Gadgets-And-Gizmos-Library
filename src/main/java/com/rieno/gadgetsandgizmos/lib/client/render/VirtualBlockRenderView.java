package com.rieno.gadgetsandgizmos.lib.client.render;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;

import java.util.Map;

// Supply decorative neighbours to connected models without adding blocks or live block entities
public record VirtualBlockRenderView(BlockAndTintGetter delegate, Map<BlockPos, BlockState> blocks) implements BlockAndTintGetter{
    public VirtualBlockRenderView{ blocks = Map.copyOf(blocks); }
    @Override public BlockState getBlockState(BlockPos pos){
        var state = blocks.get(pos);
        return state == null ? delegate.getBlockState(pos) : state;
    }
    @Override public BlockEntity getBlockEntity(BlockPos pos){ return blocks.containsKey(pos) ? null : delegate.getBlockEntity(pos); }
    @Override public FluidState getFluidState(BlockPos pos){ return getBlockState(pos).getFluidState(); }
    @Override public float getShade(Direction face, boolean shade){ return delegate.getShade(face, shade); }
    @Override public LevelLightEngine getLightEngine(){ return delegate.getLightEngine(); }
    @Override public int getBlockTint(BlockPos pos, ColorResolver resolver){ return delegate.getBlockTint(pos, resolver); }
    @Override public int getHeight(){ return delegate.getHeight(); }
    @Override public int getMinBuildHeight(){ return delegate.getMinBuildHeight(); }
}
