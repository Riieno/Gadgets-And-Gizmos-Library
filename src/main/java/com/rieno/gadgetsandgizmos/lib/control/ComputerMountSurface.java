package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

// Describe a module's computer mounting face without exposing its content implementation
public interface ComputerMountSurface{
    Direction computerFace(BlockState state);
    int computerMountHeight(BlockState state);
    default boolean preservesControlModule(BlockState state){ return false; }
    default boolean connectsComputerStack(BlockState state){ return false; }
}
