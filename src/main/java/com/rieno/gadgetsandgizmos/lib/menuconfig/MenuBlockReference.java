package com.rieno.gadgetsandgizmos.lib.menuconfig;

import com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import java.util.UUID;

// Carry a menu owner's dimension and block type when its world is absent on the client
public record MenuBlockReference(String dimension, BlockState state){
    public static void encode(RegistryFriendlyByteBuf buffer, BlockEntity owner){
        buffer.writeUtf(owner.getLevel().dimension().location().toString(), 256);
        buffer.writeNbt(NbtUtils.writeBlockState(owner.getBlockState()));
    }
    public static MenuBlockReference decode(RegistryFriendlyByteBuf buffer){
        String dimension = buffer.readUtf(256);
        var state = NbtUtils.readBlockState(buffer.registryAccess().lookupOrThrow(Registries.BLOCK), buffer.readNbt());
        return new MenuBlockReference(dimension, state);
    }
    public BlockEntity resolveClient(Level level, BlockPos pos, UUID body){
        if(level == null || !level.isClientSide) return null;
        if(level.dimension().location().toString().equals(dimension)){
            var existing = WorldSpaces.find(level, body, pos, true);
            if(existing != null && existing.getBlockState().getBlock() == state.getBlock()) return existing;
        }
        if(!(state.getBlock() instanceof EntityBlock block)) return null;
        var mirror = block.newBlockEntity(pos, state);
        if(mirror != null){
            mirror.setLevel(level);
            if(mirror instanceof com.rieno.gadgetsandgizmos.lib.blockentity.SyncedBlockEntity synced) synced.markVirtual();
        }
        return mirror;
    }
}
