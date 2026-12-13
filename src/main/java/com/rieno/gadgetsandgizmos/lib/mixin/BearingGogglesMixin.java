package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.kinetics.BearingAttachments;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.List;

@Mixin(KineticBlockEntity.class)
public abstract class BearingGogglesMixin{
    @Inject(method = "addToGoggleTooltip", at = @At("RETURN"), cancellable = true, remap = false)
    private void gadgetsngizmos$upgrade(List<Component> tooltip, boolean sneaking, CallbackInfoReturnable<Boolean> ci){
        if(BearingAttachments.addTooltip((BlockEntity)(Object)this, tooltip)) ci.setReturnValue(true);
    }
}
