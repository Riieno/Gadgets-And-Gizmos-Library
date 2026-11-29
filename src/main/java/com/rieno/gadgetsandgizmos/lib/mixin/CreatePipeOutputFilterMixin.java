package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.create.PipeOutputFilters;
import com.simibubi.create.content.fluids.FluidTransportBehaviour;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.FluidStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Pipes pulling from multi-fluid storage pick a fluid one of their smart pipe outputs will accept
@Mixin(value = FluidTransportBehaviour.class, remap = false)
public abstract class CreatePipeOutputFilterMixin{
    @Inject(method = "canPullFluidFrom", at = @At("RETURN"), cancellable = true)
    private void gadgetsngizmos$outputFilters(FluidStack fluid, BlockState state, Direction direction,
                                              CallbackInfoReturnable<Boolean> cir){
        if(!cir.getReturnValueZ() || fluid.isEmpty()) return;
        if(!PipeOutputFilters.accepts((FluidTransportBehaviour)(Object)this, fluid, direction)) cir.setReturnValue(false);
    }
}
