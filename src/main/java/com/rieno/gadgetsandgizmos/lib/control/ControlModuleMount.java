package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

// Describe the controller face exposed by a compatible ship control module
public interface ControlModuleMount{
    Direction controlFace(BlockState state);
}
