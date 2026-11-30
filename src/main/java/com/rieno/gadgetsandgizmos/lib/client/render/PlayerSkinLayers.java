package com.rieno.gadgetsandgizmos.lib.client.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

import java.util.function.Consumer;

// Preserve transparent animated face geometry while blending the player's outer skin
public final class PlayerSkinLayers{
    private PlayerSkinLayers(){}

    public static RenderType baseRenderType(ResourceLocation texture){
        return RenderType.entityCutoutNoCull(texture);
    }

    public static void render(PlayerModel<?> model, ResourceLocation texture, VertexConsumer baseBuffer,
                              MultiBufferSource buffers, Consumer<VertexConsumer> draw){
        ModelPart[] outer = {model.hat, model.jacket, model.leftSleeve,
                model.rightSleeve, model.leftPants, model.rightPants};
        ModelPart[] base = {model.head, model.body, model.leftArm,
                model.rightArm, model.leftLeg, model.rightLeg};
        boolean[] outerVisible = visibility(outer);
        try{
            setVisible(outer, false);
            draw.accept(baseBuffer);
        }finally{
            restore(outer, outerVisible);
        }
        boolean[] baseVisible = visibility(base);
        try{
            setVisible(base, false);
            draw.accept(buffers.getBuffer(RenderType.entityTranslucent(texture)));
        }finally{
            restore(base, baseVisible);
        }
    }

    private static boolean[] visibility(ModelPart[] parts){
        boolean[] visible = new boolean[parts.length];
        for(int idx = 0; idx < parts.length; idx++) visible[idx] = parts[idx].visible;
        return visible;
    }

    private static void setVisible(ModelPart[] parts, boolean visible){
        for(ModelPart part : parts) part.visible = visible;
    }

    private static void restore(ModelPart[] parts, boolean[] visible){
        for(int idx = 0; idx < parts.length; idx++) parts[idx].visible = visible[idx];
    }
}
