package com.rieno.gadgetsandgizmos.lib.physics;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

// Describe one assembly move without exposing the physics implementation
public interface BlockAssemblyTransform extends java.util.function.UnaryOperator<BlockPos>{
    ServerLevel getLevel();
    default Object token(){ return this; }
}
