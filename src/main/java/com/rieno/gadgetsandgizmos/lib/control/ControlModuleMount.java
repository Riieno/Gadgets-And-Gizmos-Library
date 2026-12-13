package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

// Describe the controller face exposed by a compatible ship control module
public interface ControlModuleMount{
    Direction controlFace(BlockState state);

    default boolean supportsComputer(BlockState state, Direction computerNormal, Direction towardModule){
        return controlFace(state) == computerNormal && towardModule == computerNormal.getOpposite();
    }
}
