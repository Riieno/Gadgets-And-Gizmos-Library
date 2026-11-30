package com.rieno.gadgetsandgizmos.lib.blockentity;

import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

// Expose an embedded component through its native block-entity contract
public interface EmbeddedBlockEntityProvider{
    @Nullable BlockEntity getEmbeddedBlockEntityPreview();
    // Shape workers may only inspect immutable geometry, never lazy live previews
    default @Nullable EmbeddedBlockShapes.Snapshot getEmbeddedBlockShapeSnapshot(){ return null; }
    default net.minecraft.world.phys.Vec3 embeddedBlockOffset(){ return net.minecraft.world.phys.Vec3.ZERO; }
    default @Nullable net.minecraft.world.level.block.state.BlockState getEmbeddedBlockState(){
        var child = getEmbeddedBlockEntityPreview();
        return child == null ? null : child.getBlockState();
    }
    void setEmbeddedBlockState(@Nullable net.minecraft.world.level.block.state.BlockState state,
            @Nullable net.minecraft.world.level.block.state.BlockState material,
            @Nullable net.minecraft.nbt.CompoundTag data);

    // Save changes without forcing hosts with live children to recreate their component
    default void updateEmbeddedBlockEntity(BlockEntity child){
        setEmbeddedBlockState(child.getBlockState(), null, EmbeddedBlockEntities.snapshot(child, false));
    }
}
