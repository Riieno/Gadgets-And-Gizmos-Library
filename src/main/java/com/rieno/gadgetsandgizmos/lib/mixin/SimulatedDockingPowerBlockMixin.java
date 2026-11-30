package com.rieno.gadgetsandgizmos.lib.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.rieno.gadgetsandgizmos.lib.compat.simulated.SimulatedDockingApi;
import dev.simulated_team.simulated.content.blocks.docking_connector.DockingConnectorBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// Apply retained automation power to the native block's neighbor-driven POWERED property as well
@Mixin(value = DockingConnectorBlock.class, remap = false)
public abstract class SimulatedDockingPowerBlockMixin{
    @WrapOperation(method = "neighborChanged", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;hasNeighborSignal(Lnet/minecraft/core/BlockPos;)Z"))
    private boolean gadgetsngizmos$retainPower(Level level, BlockPos pos, Operation<Boolean> original){
        return SimulatedDockingApi.effectivePower(level, pos, original.call(level, pos));
    }
}
