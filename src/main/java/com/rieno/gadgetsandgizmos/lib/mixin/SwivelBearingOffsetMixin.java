package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.kinetics.BearingAttachments;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

// Move only the body's attachment anchor; the head keeps its own local attachment frame
@Mixin(targets = "dev.simulated_team.simulated.content.blocks.swivel_bearing.SwivelBearingBlockEntity", remap = false)
public abstract class SwivelBearingOffsetMixin{
    @ModifyArg(method = "attachConstraints", at = @At(value = "INVOKE", target = "Ldev/ryanhcode/sable/api/physics/constraint/RotaryConstraintConfiguration;<init>(Lorg/joml/Vector3dc;Lorg/joml/Vector3dc;Lorg/joml/Vector3dc;Lorg/joml/Vector3dc;)V"), index = 0)
    private Vector3dc gadgetsngizmos$offset(Vector3dc anchor){ return BearingAttachments.offsetAnchor((BlockEntity)(Object)this, new Vector3d(anchor)); }
}
