package com.rieno.gadgetsandgizmos.lib.client.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

// Match Minecraft depth settings when other renderers copy between primary and secondary scenes
public final class SceneRenderTargets{
    private SceneRenderTargets(){}

    // Scope framebuffer allocation and render callbacks without changing their caller's draw destination
    public static Runnable saveBindings(){
        RenderSystem.assertOnRenderThread();
        int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int[] viewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
        return () -> {
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
            RenderSystem.viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
        };
    }

    // Create an owned target with the source's standard Minecraft depth and stencil settings
    public static TextureTarget createLike(RenderTarget source, int width, int height, boolean clearError){
        RenderSystem.assertOnRenderThreadOrInit();
        TextureTarget target = new TextureTarget(width, height, source.useDepth, clearError);
        if(source.useDepth && source.isStencilEnabled()) target.enableStencil();
        return target;
    }

    // Retain smooth scene gradients before the final display draw quantizes them
    public static TextureTarget createPreciseLike(RenderTarget source, int width, int height, boolean clearError){
        RenderSystem.assertOnRenderThreadOrInit();
        TextureTarget target = new PreciseTarget(width, height, source.useDepth, clearError);
        if(source.useDepth && source.isStencilEnabled()) target.enableStencil();
        return target;
    }

    // Compare settings without reading GPU state during each frame
    public static boolean hasMatchingDepth(RenderTarget first, RenderTarget second){
        return first.useDepth == second.useDepth
                && (!first.useDepth || first.isStencilEnabled() == second.isStencilEnabled());
    }

    // Preserve the color format and filtering when Minecraft resizes or enables stencil
    private static final class PreciseTarget extends TextureTarget{
        private PreciseTarget(int width, int height, boolean useDepth, boolean clearError){
            super(width, height, useDepth, clearError);
        }

        @Override
        public void createBuffers(int width, int height, boolean clearError){
            super.createBuffers(width, height, clearError);
            GlStateManager._bindTexture(getColorTextureId());
            GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA16F, width, height,
                    0, GL11.GL_RGBA, GL11.GL_FLOAT, null);
            setFilterMode(GL11.GL_LINEAR);
            bindWrite(false);
            checkStatus();
            clear(clearError);
            unbindRead();
        }
    }


}
