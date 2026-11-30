package com.rieno.gadgetsandgizmos.lib.nbt;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

// Recreate detached block-entity snapshots only when their registered type supports the backing state
public final class BlockEntitySnapshots{
    private static final ThreadLocal<java.util.Set<BlockEntity>> INITIALIZING = new ThreadLocal<>();
    private BlockEntitySnapshots(){}

    // Initial snapshot tags must not publish world changes through their physical host
    public static boolean isInitializing(BlockEntity entity){
        var active = INITIALIZING.get();
        return active != null && active.contains(entity);
    }

    // Apply initial client state while callbacks can distinguish the detached snapshot from a live update
    public static void initializeClientSnapshot(BlockEntity entity, CompoundTag data, net.minecraft.core.HolderLookup.Provider provider){
        var active = INITIALIZING.get();
        if(active == null){
            active = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
            INITIALIZING.set(active);
        }
        if(!active.add(entity)) return;
        try{ entity.handleUpdateTag(data.copy(), provider); }
        finally{
            active.remove(entity);
            if(active.isEmpty()) INITIALIZING.remove();
        }
    }

    // Invalid state/type pairs remain unavailable without entering the logging loadStatic failure path
    public static @Nullable BlockEntity create(Level level, BlockPos pos, BlockState state, CompoundTag data){
        if(state.isAir() || !state.hasBlockEntity()) return null;
        ResourceLocation id = ResourceLocation.tryParse(data.getString("id"));
        var type = id == null ? null : BuiltInRegistries.BLOCK_ENTITY_TYPE.get(id);
        if(type == null || !type.isValid(state)) return null;
        BlockEntity res = BlockEntity.loadStatic(pos, state, data.copy(), level.registryAccess());
        if(res == null) return null;
        res.setLevel(level);
        res.clearRemoved();
        if(level.isClientSide) initializeClientSnapshot(res, data, level.registryAccess());
        return res;
    }
}
