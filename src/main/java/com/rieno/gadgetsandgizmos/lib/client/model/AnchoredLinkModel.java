package com.rieno.gadgetsandgizmos.lib.client.model;

import com.rieno.gadgetsandgizmos.lib.kinetics.BearingAttachments;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import java.util.List;

// Draw an anchored link at its owner instead of baking a second copy into the moving body
public final class AnchoredLinkModel extends BakedModelWrapper<BakedModel>{
    private static final ModelProperty<Boolean> ANCHORED = new ModelProperty<>();
    public AnchoredLinkModel(BakedModel original){ super(original); }
    @Override public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data){
        return originalModel.getModelData(level, pos, state, data).derive()
                .with(ANCHORED, BearingAttachments.linkAnchored(level.getBlockEntity(pos))).build();
    }
    @Override public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource random, ModelData data, RenderType layer){
        return Boolean.TRUE.equals(data.get(ANCHORED)) ? List.of() : originalModel.getQuads(state, side, random, data, layer);
    }
}
