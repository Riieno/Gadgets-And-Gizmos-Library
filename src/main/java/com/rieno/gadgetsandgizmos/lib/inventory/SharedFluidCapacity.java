package com.rieno.gadgetsandgizmos.lib.inventory;

// Report the total capacity shared by every fluid row in one handler
public interface SharedFluidCapacity{
    long sharedCapacity();

    static long capacity(net.neoforged.neoforge.fluids.capability.IFluidHandler handler){
        if(handler instanceof SharedFluidCapacity shared) return shared.sharedCapacity();
        if(handler instanceof net.neoforged.neoforge.fluids.capability.templates.FluidTank tank) return tank.getCapacity();
        long capacity = 0;
        for(int idx = 0; idx < handler.getTanks(); idx++) capacity += handler.getTankCapacity(idx);
        return capacity;
    }
}
