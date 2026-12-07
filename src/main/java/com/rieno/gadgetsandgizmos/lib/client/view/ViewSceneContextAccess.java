package com.rieno.gadgetsandgizmos.lib.client.view;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderBuffers;

// Scope the client fields read directly by vanilla and optional world renderers
public interface ViewSceneContextAccess{
    // Return an action which restores the previous fields after a secondary pass
    Runnable gadgetsngizmos$useViewContext(RenderTarget target, RenderBuffers buffers,
            Camera camera, LightTexture lightmap, float distance);
}
