package com.rieno.gadgetsandgizmos.lib.client.model;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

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
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

// Retain independent texture contexts for every layer and every potentially visible face
public final class ConnectedSurfaceModel extends BakedModelWrapper<BakedModel>{
    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                            DEFAULTS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Keep texture data local to this wrapper so nested models cannot overwrite it
    private final ModelProperty<int[]> textureData = new ModelProperty<>();
    private final List<ConnectedSurfaceAtlas> behaviours;

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                            FUNCTIONS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Copy the texture layers in their application order
    public ConnectedSurfaceModel(BakedModel model, ConnectedSurfaceAtlas... behaviours){
        super(Objects.requireNonNull(model, "model"));
        this.behaviours = List.of(behaviours);
    }

    // Gather all faces because schematic and Ponder sections can expose previously hidden faces
    @Override
    public ModelData getModelData(BlockAndTintGetter reader, BlockPos pos, BlockState state, ModelData data){
        ModelData base = originalModel.getModelData(reader, pos, state, data);
        int raw = 0, touching = 0;
        var shape = state.getShape(reader, pos);
        for(int x = -1; x <= 1; x++) for(int y = -1; y <= 1; y++) for(int z = -1; z <= 1; z++){
            if(x == 0 && y == 0 && z == 0 || reader.getBlockState(pos.offset(x, y, z)) != state) continue;
            int bit = 1 << (x + 1 + 3 * (y + 1) + 9 * (z + 1));
            raw |= bit;
            if(!shape.isEmpty() && (x == 0 || shape.min(Direction.Axis.X) == 0 && shape.max(Direction.Axis.X) == 1)
                    && (y == 0 || shape.min(Direction.Axis.Y) == 0 && shape.max(Direction.Axis.Y) == 1)
                    && (z == 0 || shape.min(Direction.Axis.Z) == 0 && shape.max(Direction.Axis.Z) == 1)) touching |= bit;
        }
        int[] indices = {raw, touching};
        return base.derive().with(textureData, indices).build();
    }

    // Shift each matching quad once without changing the cached source geometry
    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand,
                                    ModelData data, @Nullable RenderType renderType){
        List<BakedQuad> quads = originalModel.getQuads(state, side, rand, data, renderType);
        int[] indices = data.get(textureData);
        if(state == null || indices == null || quads.isEmpty()) return quads;
        List<BakedQuad> res = new ArrayList<>(quads.size());
        for(BakedQuad quad : quads){
            boolean mapped = false;
            for(var layer : behaviours){
                if(!layer.matches(quad)) continue;
                res.addAll(layer.map(state, quad, indices[0], indices[1]));
                mapped = true; break;
            }
            if(!mapped) res.add(quad);
        }
        return res;
    }
}
