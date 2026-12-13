package com.rieno.gadgetsandgizmos.lib.blockentity;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.List;

// Expose independently configured block models contained in one block entity
public interface BlockEntityModelLayers{
    List<Layer> modelLayers();
    default List<PartialLayer> partialModelLayers(){ return List.of(); }

    record PartialLayer(net.minecraft.resources.ResourceLocation model, Vec3 offset, net.minecraft.core.Direction facing){
        public PartialLayer{
            java.util.Objects.requireNonNull(model);
            java.util.Objects.requireNonNull(offset);
            java.util.Objects.requireNonNull(facing);
        }
    }

    record Layer(BlockState state, Vec3 offset){
        public Layer{
            java.util.Objects.requireNonNull(state);
            java.util.Objects.requireNonNull(offset);
        }
    }
}
