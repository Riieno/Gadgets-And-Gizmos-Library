package com.rieno.gadgetsandgizmos.lib.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashSet;
import java.util.Set;

// Load and draw independent baked model parts using the vanilla renderer
public final class ModelParts{
    private static final Set<ResourceLocation> MODELS = new LinkedHashSet<>();

    private ModelParts(){}

    // Request a model before the additional-model registration event
    public static synchronized ResourceLocation request(ResourceLocation id){ MODELS.add(id); return id; }

    public static synchronized void registerModels(ModelEvent.RegisterAdditional evt){
        MODELS.forEach(id -> evt.register(new ModelResourceLocation(id, "standalone")));
    }

    public static void render(ResourceLocation id, @Nullable BlockState state, PoseStack poses, VertexConsumer out, int light, int overlay){
        render(Minecraft.getInstance().getModelManager().getModel(new ModelResourceLocation(id, "standalone")), state, poses, out, light, overlay);
    }

    // Apply bound-item foil only to inventory presentations while retaining the custom geometry
    public static void renderInventoryFoil(BakedModel model, net.minecraft.world.item.ItemStack stack,
            net.minecraft.world.item.ItemDisplayContext ctx, PoseStack poses,
            net.minecraft.client.renderer.MultiBufferSource buffers, int light, int overlay){
        var out = net.minecraft.client.renderer.entity.ItemRenderer.getFoilBufferDirect(buffers,
                net.minecraft.client.renderer.RenderType.cutout(), true,
                ctx == net.minecraft.world.item.ItemDisplayContext.GUI && stack.hasFoil());
        render(model, null, poses, out, light, overlay);
    }

    // Match the unshaded geometry used by independently animated block and item parts
    public static void render(BakedModel model, @Nullable BlockState state, PoseStack poses, VertexConsumer out, int light, int overlay){
        RandomSource random = RandomSource.create();
        for(int idx = 0; idx <= Direction.values().length; idx++){
            random.setSeed(42);
            Direction face = idx == Direction.values().length ? null : Direction.values()[idx];
            for(var quad : model.getQuads(state, face, random, ModelData.EMPTY, null)){
                out.putBulkData(poses.last(), quad, 1, 1, 1, 1, light, overlay);
            }
        }
    }
}
