package com.rieno.gadgetsandgizmos.lib.client.create;

import com.simibubi.create.content.decoration.copycat.CopycatModel;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;

// Keep Create's material property outside neutral render classes
public final class CopycatModelData{
    private CopycatModelData(){}
    public static ModelData material(BlockState state){
        return ModelData.builder().with(CopycatModel.MATERIAL_PROPERTY, state).build();
    }
}
