package com.rieno.gadgetsandgizmos.lib.inventory;

import net.neoforged.neoforge.fluids.FluidStack;

// Mark the entry block's selected output as the fluid its automation network offers first
public interface FluidExtractionPolicy{
    boolean allowsFluidExtraction(FluidStack stack);

    static FluidExtractionPolicy find(net.minecraft.world.level.block.entity.BlockEntity target){
        if(target instanceof FluidExtractionPolicy policy) return policy;
        var local = LocalResourceStorages.find(target);
        return local instanceof FluidExtractionPolicy policy ? policy : null;
    }
}
