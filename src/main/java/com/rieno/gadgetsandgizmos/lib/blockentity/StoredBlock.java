package com.rieno.gadgetsandgizmos.lib.blockentity;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import org.jetbrains.annotations.Nullable;

// Temporarily take a placed block, keeping its state and block entity data so it can be put back later
public final class StoredBlock{
    private StoredBlock(){}

    // Remove the block at a position, leaving any fluid it held, and return what is needed to restore it
    public static @Nullable CompoundTag take(Level level, BlockPos pos, ItemStack item){
        if(level == null || pos == null || level.isClientSide) return null;
        BlockState state = level.getBlockState(pos);
        if(state.isAir()) return null;
        var tag = new CompoundTag();
        tag.putLong("Pos", pos.asLong());
        tag.put("State", NbtUtils.writeBlockState(state));
        var be = level.getBlockEntity(pos);
        if(be != null) tag.put("Data", be.saveWithoutMetadata(level.registryAccess()));
        if(item != null && !item.isEmpty()) tag.put("Item", item.save(level.registryAccess()));
        level.removeBlockEntity(pos);
        level.setBlock(pos, level.getFluidState(pos).createLegacyBlock(), Block.UPDATE_ALL);
        return tag;
    }

    // Put a taken block back where it was, or drop its item there when that space is no longer free
    public static boolean restore(Level level, @Nullable CompoundTag stored){
        if(level == null || level.isClientSide || stored == null || !stored.contains("Pos")) return false;
        BlockPos pos = BlockPos.of(stored.getLong("Pos"));
        BlockState state = NbtUtils.readBlockState(level.holderLookup(Registries.BLOCK), stored.getCompound("State"));
        if(state.hasProperty(BlockStateProperties.WATERLOGGED)){
            state = state.setValue(BlockStateProperties.WATERLOGGED, level.getFluidState(pos).getType() == Fluids.WATER);
        }
        if(!state.isAir() && level.getBlockState(pos).canBeReplaced() && state.canSurvive(level, pos)
                && level.setBlock(pos, state, Block.UPDATE_ALL)){
            var be = level.getBlockEntity(pos);
            if(be != null && stored.contains("Data")){
                be.loadWithComponents(stored.getCompound("Data"), level.registryAccess());
                be.setChanged();
                if(be instanceof SmartBlockEntity smart) smart.sendData();
                else level.sendBlockUpdated(pos, state, state, Block.UPDATE_ALL);
            }
            return true;
        }
        ItemStack item = ItemStack.parseOptional(level.registryAccess(), stored.getCompound("Item"));
        if(!item.isEmpty()) Block.popResource(level, pos, item);
        return false;
    }
}
