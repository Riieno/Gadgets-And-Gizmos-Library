package com.rieno.gadgetsandgizmos.lib.inventory;

import net.neoforged.neoforge.fluids.FluidStack;

// Mark the entry block's selected output as the fluid its automation network offers first
public interface FluidExtractionPolicy{
    boolean allowsFluidExtraction(FluidStack stack);
}
