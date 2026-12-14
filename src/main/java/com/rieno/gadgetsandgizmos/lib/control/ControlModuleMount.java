package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

// Describe the controller face exposed by a compatible ship control module
public interface ControlModuleMount{
    Direction controlFace(BlockState state);

    // Check the component at its physical host position
    default boolean isSupported(BlockState state,
            net.minecraft.world.level.LevelReader level, net.minecraft.core.BlockPos pos){
        var support = pos.relative(controlFace(state).getOpposite());
        return level.hasChunkAt(support) && state.canSurvive(level, pos);
    }

    default boolean supportsComputer(BlockState state, Direction computerNormal, Direction towardModule){
        return controlFace(state) == computerNormal && towardModule == computerNormal.getOpposite();
    }
}
