package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.create.MultiFluidTanks;
import com.simibubi.create.api.connectivity.ConnectivityHandler;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Return stashed extra fluids as soon as Create finishes reshaping a multiblock
@Mixin(value = ConnectivityHandler.class, remap = false)
public abstract class SharedFluidConnectivityMixin{
    @Inject(method = {"formMulti(Lnet/minecraft/world/level/block/entity/BlockEntity;)V",
            "splitMulti(Lnet/minecraft/world/level/block/entity/BlockEntity;)V"}, at = @At("RETURN"))
    private static void gadgetsngizmos$returnFluids(BlockEntity be, CallbackInfo ci){
        if(be.getLevel() != null && !be.getLevel().isClientSide) MultiFluidTanks.flush(be.getLevel());
    }
}
