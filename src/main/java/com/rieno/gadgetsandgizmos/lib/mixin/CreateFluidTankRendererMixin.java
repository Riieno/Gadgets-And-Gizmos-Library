package com.rieno.gadgetsandgizmos.lib.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.rieno.gadgetsandgizmos.lib.client.render.MultiFluidTankRenderer;
import com.rieno.gadgetsandgizmos.lib.create.MultiFluidTanks;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.simibubi.create.content.fluids.tank.FluidTankRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Draw every fluid in a shared Create tank as its own layer instead of only the first one
@Mixin(value = FluidTankRenderer.class, remap = false)
public abstract class CreateFluidTankRendererMixin{
    @Inject(method = "renderSafe(Lcom/simibubi/create/content/fluids/tank/FluidTankBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
            at = @At("HEAD"), cancellable = true)
    private void gadgetsngizmos$sharedLayers(FluidTankBlockEntity tank, float partial, PoseStack poses,
                                             MultiBufferSource buffers, int light, int overlay, CallbackInfo ci){
        if(!MultiFluidTanks.layered(tank)) return;
        MultiFluidTankRenderer.renderLayers(tank, partial, poses, buffers, light, MultiFluidTankRenderer::renderFluidLayer);
        ci.cancel();
    }
}
