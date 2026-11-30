package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.client.render.SceneRenderResources;
import com.rieno.gadgetsandgizmos.lib.client.view.ViewSceneRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

// Grow camera mesh buffers on demand instead of preallocating large buffers for every face and pass
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.compile.ChunkBuildBuffers", remap = false)
public abstract class ViewSceneSodiumBuildBuffersMixin{
    @ModifyArg(method = "<init>", at = @At(value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/vertex/builder/ChunkMeshBufferBuilder;<init>(Lnet/caffeinemc/mods/sodium/client/render/chunk/vertex/format/ChunkVertexType;I)V"),
            index = 1, require = 0, remap = false)
    private int captureInitialVertices(int requested){
        return SceneRenderResources.initialMeshVertices(requested, ViewSceneRenderer.isCapturing());
    }
}
