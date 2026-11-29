package com.rieno.gadgetsandgizmos.lib.blockentity;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.List;

// Expose independently configured block models contained in one block entity
public interface BlockEntityModelLayers{
    List<Layer> modelLayers();

    record Layer(BlockState state, Vec3 offset){
        public Layer{
            java.util.Objects.requireNonNull(state);
            java.util.Objects.requireNonNull(offset);
        }
    }
}
