package com.rieno.gadgetsandgizmos.lib.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.rieno.gadgetsandgizmos.lib.client.view.ViewSceneRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

// Keep global deferred attachments and their cached framebuffer names in the primary view
@Pseudo
@Mixin(targets = "foundry.veil.impl.client.render.dynamicbuffer.DynamicBufferManager", remap = false)
public abstract class ViewSceneVeilBuffersMixin{
    @WrapMethod(method = "isEnabled")
    private boolean primaryBuffers(Operation<Boolean> original){
        return !ViewSceneRenderer.isCapturing() && original.call();
    }
}
