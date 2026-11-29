package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.virtualkinetics.VirtualKineticProvider;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Invalidate virtual components through the method declared by Create's smart block entities
@Mixin(value = SmartBlockEntity.class, remap = false)
public abstract class VirtualKineticSmartBlockEntityMixin{
    @Inject(method = "invalidate", at = @At("TAIL"))
    private void gadgetsngizmos$invalidateVirtualKinetics(CallbackInfo ci){
        if(!((Object)this instanceof VirtualKineticProvider provider)) return;
        for(var virtual:provider.ct$getVirtualKinetics()) virtual.invalidate();
    }
}
