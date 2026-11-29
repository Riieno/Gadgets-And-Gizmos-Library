package com.rieno.gadgetsandgizmos.lib.probe;

import com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

// Inspect an installed block without loading chunks or creating block entities
public final class LoadedBlockAccess{
    private LoadedBlockAccess(){}

    public static @Nullable BlockState blockState(@Nullable Level level, @Nullable UUID scope, @Nullable BlockPos pos){
        return WorldSpaces.loadedBlockState(level, scope, pos);
    }
    public static @Nullable BlockEntity blockEntity(@Nullable Level level, @Nullable UUID scope, @Nullable BlockPos pos){
        return WorldSpaces.loadedBlockEntity(level, scope, pos);
    }
    public static <T extends BlockEntity> @Nullable T blockEntity(Level level, @Nullable UUID scope, BlockPos pos, Class<T> type){
        BlockEntity entity = blockEntity(level, scope, pos);
        return type.isInstance(entity) ? type.cast(entity) : null;
    }
}
