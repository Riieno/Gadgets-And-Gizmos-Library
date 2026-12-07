package com.rieno.gadgetsandgizmos.lib.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.rieno.gadgetsandgizmos.lib.client.view.ViewSceneRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.OutlineBufferSource;
import net.minecraft.client.renderer.RenderBuffers;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

// Keep camera geometry in its owned buffers even when other getters return a batching wrapper
@Mixin(RenderBuffers.class)
public abstract class ViewSceneRenderBuffersMixin{
    @Shadow @Final private MultiBufferSource.BufferSource bufferSource;
    @Shadow @Final private MultiBufferSource.BufferSource crumblingBufferSource;
    @Shadow @Final private OutlineBufferSource outlineBufferSource;

    // Flush camera entities through the normal layer order while their view matrix is active
    @WrapMethod(method = "bufferSource")
    private MultiBufferSource.BufferSource captureEntities(Operation<MultiBufferSource.BufferSource> original){
        RenderBuffers capture = ViewSceneRenderer.captureBuffers();
        if(capture == null) return original.call();
        return capture == (Object) this ? bufferSource : capture.bufferSource();
    }

    // Keep block damage in the same scene without an optional unflushable wrapper
    @WrapMethod(method = "crumblingBufferSource")
    private MultiBufferSource.BufferSource captureDamage(Operation<MultiBufferSource.BufferSource> original){
        RenderBuffers capture = ViewSceneRenderer.captureBuffers();
        if(capture == null) return original.call();
        return capture == (Object) this ? crumblingBufferSource : capture.crumblingBufferSource();
    }

    // Stored render-buffer references must keep outlines in the secondary scene too
    @WrapMethod(method = "outlineBufferSource")
    private OutlineBufferSource captureOutlines(Operation<OutlineBufferSource> original){
        RenderBuffers capture = ViewSceneRenderer.captureBuffers();
        if(capture == null) return original.call();
        return capture == (Object) this ? outlineBufferSource : capture.outlineBufferSource();
    }
}
