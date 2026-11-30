package com.rieno.gadgetsandgizmos.lib.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector4f;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;

// Exercise the empty head roots and transparent faces used by animated player resource packs
public final class AnimatedPlayerSkinChecks{
    private static int checks;
    public static void main(String[] args){
        net.neoforged.fml.loading.LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        net.minecraft.SharedConstants.tryDetectVersion(); net.minecraft.server.Bootstrap.bootStrap();
        var root = PlayerModel.createMesh(CubeDeformation.NONE, false).getRoot().bake(64, 64);
        var model = new PlayerModel<>(root, false);
        var normalPose = new PoseStack();
        AccessoryHeadwearRenderer.transformHat(model, normalPose, false, 0);
        var parts = new java.util.HashMap<String, ModelPart>();
        for(String name : List.of("head", "hat", "body", "right_arm", "left_arm", "right_leg", "left_leg",
                "right_sleeve", "left_sleeve", "right_pants", "left_pants", "jacket", "ear", "cloak")){
            parts.put(name, root.getChild(name));
        }
        parts.put("head", new ModelPart(List.of(), Map.of("animated_face", model.head)));
        var animated = new PlayerModel<>(new ModelPart(List.of(), parts), false);
        check(animated.head.isEmpty(), "Animated player heads can have no root cubes");
        var animatedPose = new PoseStack();
        AccessoryHeadwearRenderer.transformHat(animated, animatedPose, false, 0);
        check(animatedPose.last().pose().equals(normalPose.last().pose()), "Moving head cubes into children keeps the hat on the same head position");
        var crown = new Vector4f(0, 0, 0, 1).mul(animatedPose.last().pose());
        check(crown.y < -0.3F, "The pilot cap retains its half-block head lift instead of sitting on the shoulders");
        animated.head.xRot = 0.35F;
        var tilted = new PoseStack(); AccessoryHeadwearRenderer.transformHat(animated, tilted, false, 0);
        check(!tilted.last().pose().equals(animatedPose.last().pose()), "The cap follows the posed head");

        var texture = ResourceLocation.withDefaultNamespace("textures/entity/player/wide/steve.png");
        check(PlayerSkinLayers.baseRenderType(texture) == RenderType.entityCutoutNoCull(texture), "Animated eye masks use alpha testing instead of opaque pixels");
        VertexConsumer vertex = (VertexConsumer)Proxy.newProxyInstance(AnimatedPlayerSkinChecks.class.getClassLoader(),
                new Class[]{VertexConsumer.class}, (proxy, method, values) -> proxy);
        int[] passes = {0};
        animated.leftArm.visible = false;
        PlayerSkinLayers.render(animated, texture, vertex, type -> vertex, buffer -> {
            if(passes[0]++ == 0){
                check(animated.head.visible && !animated.hat.visible, "Face and expression children draw in the alpha-tested base pass");
            }else check(!animated.head.visible && animated.hat.visible, "Outer skin draws separately with alpha blending");
        });
        check(passes[0] == 2 && animated.head.visible && animated.hat.visible && !animated.leftArm.visible,
                "Both skin passes restore the original visibility including hidden arms");
        try{
            PlayerSkinLayers.render(animated, texture, vertex, type -> vertex, buffer -> { throw new IllegalStateException("draw"); });
        }catch(IllegalStateException expected){
            check(animated.head.visible && animated.hat.visible && !animated.leftArm.visible, "A failed render restores the shared player model");
        }
        passes[0] = 0;
        try{
            PlayerSkinLayers.render(animated, texture, vertex, type -> vertex, buffer -> {
                if(++passes[0] == 2) throw new IllegalStateException("overlay");
            });
        }catch(IllegalStateException expected){
            check(animated.head.visible && animated.hat.visible && !animated.leftArm.visible, "A failed outer skin pass restores the shared head and limbs");
        }
        System.out.println("Animated player skin checks passed: " + checks + " assertions");
    }
    private static void check(boolean value, String message){ if(!value) throw new AssertionError(message); checks++; }
}
