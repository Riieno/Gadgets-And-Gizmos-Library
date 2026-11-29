package com.rieno.gadgetsandgizmos.lib.mixin;

import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

// Swap a Create tank's storage and rebuild its cached capability
@Mixin(value = FluidTankBlockEntity.class, remap = false)
public interface CreateFluidTankAccess{
    @Accessor("tankInventory")
    FluidTank gadgetsngizmos$tankInventory();

    @Accessor("tankInventory")
    void gadgetsngizmos$setTankInventory(FluidTank tank);

    @Accessor("fluidCapability")
    IFluidHandler gadgetsngizmos$fluidCapability();

    @Accessor("fluidCapability")
    void gadgetsngizmos$setFluidCapability(IFluidHandler handler);

    @Invoker("refreshCapability")
    void gadgetsngizmos$refreshCapability();

    @Invoker("onFluidStackChanged")
    void gadgetsngizmos$onFluidStackChanged(FluidStack stack);
}
