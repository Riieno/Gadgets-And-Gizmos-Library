package com.rieno.gadgetsandgizmos.lib.client.view;

import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderBuffers;

// Keep direct GameRenderer field reads consistent with the active scene
public interface ViewSceneCameraAccess{
    Runnable gadgetsngizmos$useViewCamera(Camera camera, LightTexture lightmap,
            RenderBuffers buffers, float distance);
}
