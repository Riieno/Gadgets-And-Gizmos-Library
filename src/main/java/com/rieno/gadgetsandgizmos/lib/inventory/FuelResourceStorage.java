package com.rieno.gadgetsandgizmos.lib.inventory;

// Expose an explicitly selected fuel view independently of ordinary cargo and pump output
public interface FuelResourceStorage{
    ResourceRouting.Pool fuelResources();

    // Converted storage supplies the fuel contract through its local-resource adapter
    static FuelResourceStorage find(net.minecraft.world.level.block.entity.BlockEntity target){
        if(target instanceof FuelResourceStorage storage) return storage;
        var local = LocalResourceStorages.find(target);
        return local instanceof FuelResourceStorage storage ? storage : null;
    }
}
