package com.rieno.gadgetsandgizmos.lib.client.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import foundry.veil.api.client.render.framebuffer.AdvancedFbo;
import foundry.veil.api.client.render.framebuffer.AdvancedFboTextureAttachment;
import foundry.veil.api.client.render.texture.TextureFilter;
import org.lwjgl.opengl.GL30;

// Borrow Minecraft attachments only while the optional perspective renderer is installed
public final class VeilSceneRenderTargets{
    private VeilSceneRenderTargets(){}
    // Share live attachments with Veil while leaving texture ownership with the source target
    public static AdvancedFbo wrap(RenderTarget target){
        RenderSystem.assertOnRenderThreadOrInit();
        var builder = AdvancedFbo.withSize(target.width, target.height)
                .addColorTextureWrapper(target.getColorTextureId());
        if(target.useDepth){
            if(target.isStencilEnabled()) builder.setDepthBuffer(new SharedDepthStencil(target));
            else builder.setDepthTextureWrapper(target.getDepthTextureId());
        }
        return builder.build(true);
    }

    // Expose both aspects of a borrowed depth-stencil texture without allocating another attachment
    private static final class SharedDepthStencil extends AdvancedFboTextureAttachment{
        private final int texture;

        private SharedDepthStencil(RenderTarget target){
            super(GL30.GL_DEPTH_STENCIL_ATTACHMENT, GL30.GL_DEPTH_STENCIL, GL30.GL_DEPTH32F_STENCIL8,
                    target.width, target.height, 0, TextureFilter.CLAMP, null);
            texture = target.getDepthTextureId();
        }

        // Return the attachment owned by the Minecraft target
        @Override
        public int getId(){ return texture; }

        // The source has already allocated this texture
        @Override
        public void create(){}

        // The source releases its texture after the framebuffer wrapper is freed
        @Override
        public void free(){}
    }
}
