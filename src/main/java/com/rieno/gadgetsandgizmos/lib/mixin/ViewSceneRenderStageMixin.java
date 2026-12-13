package com.rieno.gadgetsandgizmos.lib.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.rieno.gadgetsandgizmos.lib.client.render.SceneRenderTargets;
import com.rieno.gadgetsandgizmos.lib.client.view.ViewSceneRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.neoforged.neoforge.client.ClientHooks;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;

// Keep render-stage callbacks inside the framebuffer and viewport owned by their level pass
@Mixin(value = ClientHooks.class, remap = false)
public abstract class ViewSceneRenderStageMixin{
    // Restore the scene after callbacks clear or draw into their own full-size targets
    @WrapMethod(method = "dispatchRenderStage(Lnet/neoforged/neoforge/client/event/RenderLevelStageEvent$Stage;"
            + "Lnet/minecraft/client/renderer/LevelRenderer;Lcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;ILnet/minecraft/client/Camera;"
            + "Lnet/minecraft/client/renderer/culling/Frustum;)V")
    private static void preserveCaptureTarget(RenderLevelStageEvent.Stage stage, LevelRenderer renderer,
            PoseStack stack, Matrix4f view, Matrix4f projection, int tick, Camera camera, Frustum frustum,
            Operation<Void> original){
        if(!ViewSceneRenderer.isCapturing()){
            original.call(stage, renderer, stack, view, projection, tick, camera, frustum);
            return;
        }
        Runnable restore = SceneRenderTargets.saveBindings();
        try{
            original.call(stage, renderer, stack, view, projection, tick, camera, frustum);
        }finally{
            restore.run();
        }
    }
}
