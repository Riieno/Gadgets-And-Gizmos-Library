package com.rieno.gadgetsandgizmos.lib.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.rieno.gadgetsandgizmos.lib.client.model.ModelGeometry;
import com.rieno.gadgetsandgizmos.lib.geometry.ModelInsertionPose;
import com.rieno.gadgetsandgizmos.lib.geometry.PlanarSurface;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

// Render an inserted item's raw geometry with a shared slot fit and insertion fraction.
public final class InsertedItemRenderer{
    private InsertedItemRenderer(){}
    public static void render(ItemStack stack, ResourceLocation geometry, PlanarSurface slot, Direction leadingEdge,
            double fraction, PoseStack poses, MultiBufferSource buffers, int light, int overlay){
        if(stack.isEmpty() || slot == null) return;
        var shape = ModelGeometry.shape(geometry);
        if(shape == null || shape.isEmpty()) return;
        poses.pushPose();
        try{
            poses.mulPose(ModelInsertionPose.fit(slot, shape.bounds(), fraction, leadingEdge));
            var model = Minecraft.getInstance().getItemRenderer().getModel(stack, null, null, 0);
            ModelParts.renderInventoryFoil(model, stack, ItemDisplayContext.NONE, poses, buffers, light, overlay);
        }finally{ poses.popPose(); }
    }
}
