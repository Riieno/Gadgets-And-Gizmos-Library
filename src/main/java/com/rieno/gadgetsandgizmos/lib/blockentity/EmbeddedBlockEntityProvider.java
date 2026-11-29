package com.rieno.gadgetsandgizmos.lib.blockentity;

import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

// Expose an embedded component through its native block-entity contract
public interface EmbeddedBlockEntityProvider{
    @Nullable BlockEntity getEmbeddedBlockEntityPreview();
    void setEmbeddedBlockState(@Nullable net.minecraft.world.level.block.state.BlockState state,
            @Nullable net.minecraft.world.level.block.state.BlockState material,
            @Nullable net.minecraft.nbt.CompoundTag data);
}
