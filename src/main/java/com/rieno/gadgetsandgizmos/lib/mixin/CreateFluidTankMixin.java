package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.create.MultiFluidTanks;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Keep multi-fluid storage across saves, client syncs and Create's multiblock reshaping
@Mixin(value = FluidTankBlockEntity.class, remap = false)
public abstract class CreateFluidTankMixin{
    @Inject(method = "read", at = @At("HEAD"))
    private void gadgetsngizmos$selectStorage(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket, CallbackInfo ci){
        MultiFluidTanks.beforeRead((FluidTankBlockEntity)(Object)this, tag);
    }

    @Inject(method = "removeController", at = @At("HEAD"))
    private void gadgetsngizmos$stashFluids(boolean keepContents, CallbackInfo ci){
        MultiFluidTanks.beforeRemoveController((FluidTankBlockEntity)(Object)this);
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void gadgetsngizmos$sharedTick(CallbackInfo ci){
        MultiFluidTanks.tick((FluidTankBlockEntity)(Object)this);
    }
}
