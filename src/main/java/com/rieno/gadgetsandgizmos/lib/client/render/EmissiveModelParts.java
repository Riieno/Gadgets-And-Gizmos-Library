package com.rieno.gadgetsandgizmos.lib.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;

import java.util.List;
import java.util.function.IntPredicate;
import java.util.function.IntUnaryOperator;

// Separate selected tint groups from chunk geometry so their emissive colors can change every frame.
public final class EmissiveModelParts extends BakedModelWrapper<BakedModel>{
    private static final Direction[] DIRECTIONS = Direction.values();
    private final IntPredicate groups;

    public EmissiveModelParts(BakedModel original, IntPredicate groups){
        super(original);
        this.groups = groups;
    }

    @Override
    public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource random){
        return withoutParts(originalModel.getQuads(state, side, random));
    }

    @Override
    public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource random, ModelData data, RenderType layer){
        return withoutParts(originalModel.getQuads(state, side, random, data, layer));
    }

    private List<BakedQuad> withoutParts(List<BakedQuad> quads){
        return quads.stream().filter(quad -> !selected(quad)).toList();
    }

    private boolean selected(BakedQuad quad){
        return quad.isTinted() && groups.test(quad.getTintIndex());
    }

    // Draw the original, already-oriented faces with a live RGB tint for each selected group.
    public void render(PoseStack pose, MultiBufferSource buffers, BlockState state, IntUnaryOperator colors){
        var vertices = buffers.getBuffer(RenderType.entityTranslucentEmissive(TextureAtlas.LOCATION_BLOCKS, true));
        RandomSource random = RandomSource.create(42);
        for(int idx = 0; idx <= DIRECTIONS.length; idx++){
            Direction side = idx == DIRECTIONS.length ? null : DIRECTIONS[idx];
            random.setSeed(42);
            for(BakedQuad quad : originalModel.getQuads(state, side, random, ModelData.EMPTY, null)){
                if(!selected(quad)) continue;
                int color = colors.applyAsInt(quad.getTintIndex());
                vertices.putBulkData(pose.last(), quad, (color >> 16 & 255) / 255F,
                        (color >> 8 & 255) / 255F, (color & 255) / 255F, 1F,
                        LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            }
        }
    }
}
