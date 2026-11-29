package com.rieno.gadgetsandgizmos.lib.inventory;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;

// Treat each shared chest or Create multiblock inventory as one storage target
public final class ContainerStorageIdentity{
    private static final java.util.Map<ResourceLocation, java.util.function.Function<BlockEntity, BlockPos>> PROVIDERS = new java.util.LinkedHashMap<>();
    private ContainerStorageIdentity(){}

    // Register an optional inventory owner without exposing its implementation types
    public static void register(ResourceLocation id, java.util.function.Function<BlockEntity, BlockPos> provider){
        if(PROVIDERS.putIfAbsent(java.util.Objects.requireNonNull(id), java.util.Objects.requireNonNull(provider)) != null)
            throw new IllegalArgumentException("Storage identity provider is already registered: " + id);
    }

    public static BlockPos position(Level level, BlockPos pos){
        if(level == null || !level.isLoaded(pos)) return pos;
        var be = com.rieno.gadgetsandgizmos.lib.access.LoadedBlockEntities.get(level, pos);
        if(be != null) for(var provider : PROVIDERS.values()){
            BlockPos controller = provider.apply(be);
            if(controller != null) return controller.immutable();
        }
        var state = level.getBlockState(pos);
        if(state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE){
            BlockPos other = pos.relative(ChestBlock.getConnectedDirection(state));
            if(level.isLoaded(other) && level.getBlockState(other).getBlock() == state.getBlock()) return pos.compareTo(other) < 0 ? pos : other;
        }
        return pos;
    }
}
