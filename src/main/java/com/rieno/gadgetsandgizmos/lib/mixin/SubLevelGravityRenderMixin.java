package com.rieno.gadgetsandgizmos.lib.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.rieno.gadgetsandgizmos.lib.physics.SubLevelGravityApi;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// Sable rotates models around the eyes; compensate within that matrix to leave the feet fixed
@Mixin(EntityRenderDispatcher.class)
public abstract class SubLevelGravityRenderMixin{
    @WrapOperation(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;render(Lnet/minecraft/world/entity/Entity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"))
    private void gadgetsngizmos$feetPivot(EntityRenderer<Entity> renderer, Entity entity, float yaw, float partialTicks,
            PoseStack stack, MultiBufferSource buffers, int light, Operation<Void> original){
        var tilt = SubLevelGravityApi.orientation(entity, partialTicks, body -> body instanceof ClientSubLevel client
                ? client.renderPose(partialTicks) : body.logicalPose());
        if(tilt == null){
            original.call(renderer, entity, yaw, partialTicks, stack, buffers, light);
            return;
        }
        var feet = new net.minecraft.world.phys.Vec3(entity.xo, entity.yo, entity.zo).lerp(entity.position(), partialTicks);
        var renderedEye = SubLevelGravityApi.eyePosition(feet, tilt, entity.getEyeHeight());
        var offset = SubLevelGravityApi.renderPivotCorrection(tilt, entity.getEyePosition().subtract(entity.position()),
                entity.getEyePosition(partialTicks).subtract(renderedEye));
        stack.pushPose();
        try{
            stack.translate(offset.x, offset.y, offset.z);
            original.call(renderer, entity, yaw, partialTicks, stack, buffers, light);
        }finally{
            stack.popPose();
        }
    }
}
