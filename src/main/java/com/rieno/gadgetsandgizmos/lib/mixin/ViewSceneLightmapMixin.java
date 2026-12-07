package com.rieno.gadgetsandgizmos.lib.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.rieno.gadgetsandgizmos.lib.client.view.ViewSceneRenderer;
import com.rieno.gadgetsandgizmos.lib.client.view.ViewSceneCameraAccess;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderBuffers;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;

// Keep feed lighting separate from shader packs and the player's render passes
@Mixin(GameRenderer.class)
public abstract class ViewSceneLightmapMixin implements ViewSceneCameraAccess{
    @Shadow @Final @Mutable private Camera mainCamera;
    @Shadow @Final @Mutable private LightTexture lightTexture;
    @Shadow @Final @Mutable private RenderBuffers renderBuffers;
    @Shadow private float renderDistance;

    @Override
    public Runnable gadgetsngizmos$useViewCamera(Camera camera, LightTexture lightmap,
            RenderBuffers buffers, float distance){
        Camera prevCamera = mainCamera;
        LightTexture prevLightmap = lightTexture;
        RenderBuffers prevBuffers = renderBuffers;
        float prevDistance = renderDistance;
        mainCamera = camera;
        lightTexture = lightmap;
        renderBuffers = buffers;
        renderDistance = distance;
        return () -> {
            mainCamera = prevCamera;
            lightTexture = prevLightmap;
            renderBuffers = prevBuffers;
            renderDistance = prevDistance;
        };
    }
    // Bind the vanilla lightmap owned and refreshed by the active feed
    @WrapMethod(method = "lightTexture")
    private LightTexture captureLightmap(Operation<LightTexture> original){
        LightTexture light = ViewSceneRenderer.captureLightmap();
        return light == null ? original.call() : light;
    }
}
