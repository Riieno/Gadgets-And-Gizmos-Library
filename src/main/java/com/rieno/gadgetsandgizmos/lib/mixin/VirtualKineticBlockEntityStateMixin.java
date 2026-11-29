package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.virtualkinetics.VirtualKineticProvider;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Propagate host state at the base methods inherited by Create's kinetic block entities
@Mixin(BlockEntity.class)
public abstract class VirtualKineticBlockEntityStateMixin{
    @Inject(method = "setLevel", at = @At("TAIL"))
    private void gadgetsngizmos$setVirtualLevel(Level level, CallbackInfo ci){
        if(!((Object)this instanceof VirtualKineticProvider provider)) return;
        for(var virtual:provider.ct$getVirtualKinetics()) virtual.setLevel(level);
    }

    @Inject(method = "setBlockState", at = @At("TAIL"))
    private void gadgetsngizmos$setVirtualState(BlockState state, CallbackInfo ci){
        if(!((Object)this instanceof VirtualKineticProvider provider)) return;
        for(var virtual:provider.ct$getVirtualKinetics()) virtual.setBlockState(state);
    }
}
