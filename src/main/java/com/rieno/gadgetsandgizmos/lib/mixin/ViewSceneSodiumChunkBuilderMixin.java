package com.rieno.gadgetsandgizmos.lib.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.rieno.gadgetsandgizmos.lib.client.render.SceneRenderResources;
import com.rieno.gadgetsandgizmos.lib.client.view.ViewSceneRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

// Avoid allocating another full player-sized worker pool for each camera feed
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.compile.executor.ChunkBuilder", remap = false)
public abstract class ViewSceneSodiumChunkBuilderMixin{
    @ModifyExpressionValue(method = "<init>", at = @At(value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/executor/ChunkBuilder;getThreadCount()I"),
            require = 0, remap = false)
    private int captureWorkers(int requested){
        return SceneRenderResources.workerThreads(requested, ViewSceneRenderer.isCapturing());
    }
}
