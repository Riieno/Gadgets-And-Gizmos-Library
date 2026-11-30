package com.rieno.gadgetsandgizmos.lib.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.rieno.gadgetsandgizmos.lib.compat.simulated.SimulatedDockingApi;
import dev.simulated_team.simulated.content.blocks.docking_connector.DockingConnectorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Retain SCM connector power after its docking movement has completed
@Mixin(value = DockingConnectorBlockEntity.class, remap = false)
public abstract class SimulatedDockingPowerMixin implements SimulatedDockingApi.PowerControl{
    @Unique private boolean gadgetsngizmos$automationPowered;
    @Override public boolean dockingAutomationPowered(){ return gadgetsngizmos$automationPowered; }
    @Override public void dockingAutomationPowered(boolean powered){ gadgetsngizmos$automationPowered = powered; }

    @WrapOperation(method = "updateSignal", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;hasNeighborSignal(Lnet/minecraft/core/BlockPos;)Z"))
    private boolean gadgetsngizmos$retainPower(Level level, BlockPos pos, Operation<Boolean> original){
        return SimulatedDockingApi.effectivePower(level, pos, original.call(level, pos));
    }

    @Inject(method = "write", at = @At("TAIL"))
    private void gadgetsngizmos$writePower(CompoundTag tag, HolderLookup.Provider provider, boolean clientPacket, CallbackInfo ci){
        tag.putBoolean("GadgetsAutomationPowered", gadgetsngizmos$automationPowered);
    }

    @Inject(method = "read", at = @At("TAIL"))
    private void gadgetsngizmos$readPower(CompoundTag tag, HolderLookup.Provider provider, boolean clientPacket, CallbackInfo ci){
        gadgetsngizmos$automationPowered = tag.getBoolean("GadgetsAutomationPowered");
    }
}
