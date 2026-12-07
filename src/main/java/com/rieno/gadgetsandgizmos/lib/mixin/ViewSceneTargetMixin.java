package com.rieno.gadgetsandgizmos.lib.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.rieno.gadgetsandgizmos.lib.client.view.ViewSceneRenderer;
import com.rieno.gadgetsandgizmos.lib.client.view.ViewSceneWorldAccess;
import com.rieno.gadgetsandgizmos.lib.client.view.ViewSceneContextAccess;
import com.rieno.gadgetsandgizmos.lib.client.view.ViewSceneCameraAccess;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderBuffers;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;

// Route secondary world draws to the active capture framebuffer
@Mixin(Minecraft.class)
public abstract class ViewSceneTargetMixin implements ViewSceneWorldAccess, ViewSceneContextAccess{
    @Shadow @Final @Mutable public LevelRenderer levelRenderer;
    @Shadow @Final @Mutable private RenderTarget mainRenderTarget;
    @Shadow @Final @Mutable private RenderBuffers renderBuffers;
    @Shadow @Final public GameRenderer gameRenderer;

    // Swap fields as well as getters so cached accessors cannot observe the primary context
    @Override
    public Runnable gadgetsngizmos$useViewContext(RenderTarget target, RenderBuffers buffers,
            Camera camera, LightTexture lightmap, float distance){
        RenderTarget prevTarget = mainRenderTarget;
        RenderBuffers prevBuffers = renderBuffers;
        Runnable restoreCamera = ((ViewSceneCameraAccess) gameRenderer)
                .gadgetsngizmos$useViewCamera(camera, lightmap, buffers, distance);
        mainRenderTarget = target;
        renderBuffers = buffers;
        return () -> {
            mainRenderTarget = prevTarget;
            renderBuffers = prevBuffers;
            restoreCamera.run();
        };
    }

    // Give secondary draws their own terrain renderer without replacing the player's camera
    @Override
    public LevelRenderer gadgetsngizmos$swapViewRenderer(LevelRenderer renderer){
        LevelRenderer prev = levelRenderer;
        levelRenderer = renderer;
        return prev;
    }

    // Render captured translucency directly into its own bounded framebuffer
    @WrapMethod(method = "useShaderTransparency")
    private static boolean directCaptureTransparency(Operation<Boolean> original){
        return !ViewSceneRenderer.isCapturing() && original.call();
    }
    // Preserve the normal target outside a bounded capture pass
    @WrapMethod(method = "getMainRenderTarget")
    private RenderTarget captureTarget(Operation<RenderTarget> original){
        RenderTarget target = ViewSceneRenderer.captureTarget();
        return target == null ? original.call() : target;
    }
    // Leave the player's queued entity and block entity geometry untouched during captures
    @WrapMethod(method = "renderBuffers")
    private RenderBuffers captureBuffers(Operation<RenderBuffers> original){
        RenderBuffers buffers = ViewSceneRenderer.captureBuffers();
        return buffers == null ? original.call() : buffers;
    }
}
