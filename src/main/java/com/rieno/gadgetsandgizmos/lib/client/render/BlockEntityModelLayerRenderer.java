package com.rieno.gadgetsandgizmos.lib.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.rieno.gadgetsandgizmos.lib.blockentity.BlockEntityModelLayers;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;

// Draw contained block models using their own states and local offsets
public final class BlockEntityModelLayerRenderer<T extends BlockEntity & BlockEntityModelLayers> implements BlockEntityRenderer<T>{
    @Override public void render(T entity, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay){
        for(var layer : entity.modelLayers()){
            pose.pushPose();
            pose.translate(layer.offset().x, layer.offset().y, layer.offset().z);
            Minecraft.getInstance().getBlockRenderer().renderSingleBlock(layer.state(), pose, buffers, light, overlay);
            pose.popPose();
        }
        for(var layer : entity.partialModelLayers()){
            pose.pushPose();
            pose.translate(layer.offset().x + .5D, layer.offset().y, layer.offset().z + .5D);
            pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180 - layer.facing().toYRot()));
            pose.translate(-.5D, 0, -.5D);
            var model = Minecraft.getInstance().getModelManager().getModel(net.minecraft.client.resources.model.ModelResourceLocation.standalone(layer.model()));
            Minecraft.getInstance().getBlockRenderer().getModelRenderer().renderModel(pose.last(),
                    buffers.getBuffer(net.minecraft.client.renderer.RenderType.cutoutMipped()), entity.getBlockState(), model,
                    1, 1, 1, light, overlay);
            pose.popPose();
        }
        renderItems(entity, pose, buffers, light, overlay);
    }
    public static void renderItems(BlockEntity entity, PoseStack pose, MultiBufferSource buffers, int light, int overlay){
        if(entity instanceof com.rieno.gadgetsandgizmos.lib.blockentity.BlockEntityLightLayers lights) for(var indicator : lights.lightLayers()){
            pose.pushPose(); pose.translate(.5D, indicator.offsetY(), .5D);
            pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180 - indicator.facing().toYRot())); pose.translate(-.5D, 0, -.5D);
            var matrix = pose.last().pose(); var vertices = buffers.getBuffer(net.minecraft.client.renderer.RenderType.debugQuads());
            float x = (float)indicator.x(), y = (float)indicator.y(), right = (float)(indicator.x() + indicator.width()), top = (float)(indicator.y() + indicator.height());
            vertices.addVertex(matrix, x, y, -.0005F).setColor(indicator.color());
            vertices.addVertex(matrix, x, top, -.0005F).setColor(indicator.color());
            vertices.addVertex(matrix, right, top, -.0005F).setColor(indicator.color());
            vertices.addVertex(matrix, right, y, -.0005F).setColor(indicator.color());
            pose.popPose();
        }
        if(!(entity instanceof com.rieno.gadgetsandgizmos.lib.blockentity.BlockEntityItemLayers source)) return;
        for(var layer : source.insertedItemLayers()){
            pose.pushPose();
            try{
                pose.translate(.5D, layer.offsetY(), .5D);
                pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180 - layer.facing().toYRot()));
                pose.translate(-.5D, 0, -.5D);
                InsertedItemRenderer.render(layer.stack(), layer.geometry(), layer.slot(), layer.leadingEdge(),
                        layer.fraction(), pose, buffers, light, overlay);
            }finally{ pose.popPose(); }
        }
        for(var layer : source.itemLayers()){
            pose.pushPose();
            pose.translate(.5D, 0, .5D);
            pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180 - layer.facing().toYRot()));
            pose.translate(layer.center().x - .5D, layer.center().y, layer.center().z - .5D);
            pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(layer.pitch()));
            pose.scale((float)layer.scale().x, (float)layer.scale().y, (float)layer.scale().z);
            Minecraft.getInstance().getItemRenderer().renderStatic(layer.stack(), net.minecraft.world.item.ItemDisplayContext.FIXED,
                    light, overlay, pose, buffers, entity.getLevel(), 0);
            pose.popPose();
        }
    }
}
