package com.rieno.gadgetsandgizmos.lib.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.rieno.gadgetsandgizmos.lib.client.render.MultiFluidTankRenderer;
import com.rieno.gadgetsandgizmos.lib.create.MultiFluidTanks;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.simibubi.create.content.fluids.tank.FluidTankRenderer;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Addon tanks and vessels built on Create's tank use their own renderers, which only draw the first fluid
@Mixin(value = SafeBlockEntityRenderer.class, remap = false)
public abstract class CreateFluidVesselRendererMixin{
    @Inject(method = "render(Lnet/minecraft/world/level/block/entity/BlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
            at = @At("HEAD"), cancellable = true)
    private void gadgetsngizmos$vesselLayers(BlockEntity be, float partial, PoseStack poses, MultiBufferSource buffers,
                                             int light, int overlay, CallbackInfo ci){
        if(!(be instanceof FluidTankBlockEntity tank) || (Object)this instanceof FluidTankRenderer) return;
        if(!MultiFluidTanks.layered(tank)) return;
        var axis = MultiFluidTankRenderer.horizontalAxis(tank.getBlockState());
        if(axis != null) MultiFluidTankRenderer.renderHorizontalLayers(tank, axis, partial, poses, buffers, light);
        else MultiFluidTankRenderer.renderLayers(tank, partial, poses, buffers, light, MultiFluidTankRenderer::renderFluidLayer);
        ci.cancel();
    }
}
