package com.rieno.gadgetsandgizmos.lib.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.rieno.gadgetsandgizmos.lib.blockentity.EmbeddedBlockEntityProvider;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.RenderTypeHelper;
import net.neoforged.neoforge.client.model.data.ModelData;

// Draw backing models with their own material data and native block-entity renderer
public final class EmbeddedBlockRenderer{
    private static final Direction[] FACES = Direction.values();
    private static final ThreadLocal<java.util.ArrayDeque<RandomSource>> RANDOM = ThreadLocal.withInitial(java.util.ArrayDeque::new);
    private EmbeddedBlockRenderer(){}

    public static void render(BlockEntity owner, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay){
        if(!(owner instanceof EmbeddedBlockEntityProvider provider)) return;
        var state = provider.getEmbeddedBlockState();
        if(state == null) return;
        var child = provider.getEmbeddedBlockEntityPreview();
        pose.pushPose();
        var offset = provider.embeddedBlockOffset();
        pose.translate(offset.x, offset.y, offset.z);
        // Additional entity layers supplement the baked base model.
        if(state.getRenderShape() == RenderShape.MODEL)
            model(state, child, pose, buffers, light, overlay);
        if(child != null) renderEntity(child, partial, pose, buffers, light, overlay);
        pose.popPose();
    }

    public static void model(BlockState state, BlockEntity entity, PoseStack pose, MultiBufferSource buffers, int light, int overlay){
        var data = entity == null ? ModelData.EMPTY : entity.getModelData();
        var view = entity == null || entity.getLevel() == null ? null
                : new RenderView(entity.getLevel(), entity.getBlockPos(), state, entity);
        model(state, view, entity == null ? null : entity.getBlockPos(), data, pose, buffers, light, overlay);
    }

    // Preserve native model data and connected textures when a surface exists only for rendering
    public static void model(BlockState state, net.minecraft.world.level.BlockAndTintGetter view, net.minecraft.core.BlockPos pos,
            ModelData data, PoseStack pose, MultiBufferSource buffers, int light, int overlay){
        var minecraft = Minecraft.getInstance();
        var model = minecraft.getBlockRenderer().getBlockModel(state);
        if(view != null && pos != null) data = model.getModelData(view, pos, state, data);
        var pool = RANDOM.get();
        var random = pool.pollFirst();
        if(random == null) random = RandomSource.create(42);
        random.setSeed(42);
        try{
            for(var layer : model.getRenderTypes(state, random, data)){
                var vertices = buffers.getBuffer(RenderTypeHelper.getEntityRenderType(layer, false));
                for(int face = 0; face <= FACES.length; face++){
                    random.setSeed(42);
                    Direction side = face == FACES.length ? null : FACES[face];
                    for(var quad : model.getQuads(state, side, random, data, layer)){
                        int color = quad.isTinted() ? minecraft.getBlockColors().getColor(state, view, pos, quad.getTintIndex()) : 0xFFFFFF;
                        vertices.putBulkData(pose.last(), quad, (color >> 16 & 255) / 255F,
                                (color >> 8 & 255) / 255F, (color & 255) / 255F, 1, light, overlay);
                    }
                }
            }
        }finally{ if(pool.size() < 4) pool.addFirst(random); }
    }

    // Supply the contained block state while material models inspect their own world position
    private record RenderView(net.minecraft.world.level.Level delegate, net.minecraft.core.BlockPos position,
            BlockState state, BlockEntity entity) implements net.minecraft.world.level.BlockAndTintGetter{
        @Override public BlockEntity getBlockEntity(net.minecraft.core.BlockPos pos){
            return position.equals(pos) ? entity : delegate.getBlockEntity(pos);
        }
        @Override public BlockState getBlockState(net.minecraft.core.BlockPos pos){
            return position.equals(pos) ? state : delegate.getBlockState(pos);
        }
        @Override public net.minecraft.world.level.material.FluidState getFluidState(net.minecraft.core.BlockPos pos){
            return position.equals(pos) ? state.getFluidState() : delegate.getFluidState(pos);
        }
        @Override public float getShade(Direction face, boolean shade){ return delegate.getShade(face, shade); }
        @Override public net.minecraft.world.level.lighting.LevelLightEngine getLightEngine(){ return delegate.getLightEngine(); }
        @Override public int getBlockTint(net.minecraft.core.BlockPos pos, net.minecraft.world.level.ColorResolver resolver){
            return delegate.getBlockTint(pos, resolver);
        }
        @Override public int getHeight(){ return delegate.getHeight(); }
        @Override public int getMinBuildHeight(){ return delegate.getMinBuildHeight(); }
    }

    private static <T extends BlockEntity> void renderEntity(T entity, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay){
        var renderer = Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(entity);
        if(renderer != null) renderer.render(entity, partial, pose, buffers, light, overlay);
    }
}
