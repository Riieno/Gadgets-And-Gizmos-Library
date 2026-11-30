package com.rieno.gadgetsandgizmos.lib.inventory;

// Expose gross input and output without inferring throughput from net stored contents
public interface TransferTrackedStorage{
    TransferMeter.Rates transferRates();

    static TransferTrackedStorage find(net.minecraft.world.level.block.entity.BlockEntity target){
        if(target instanceof TransferTrackedStorage storage) return storage;
        var local = LocalResourceStorages.find(target);
        return local instanceof TransferTrackedStorage storage ? storage : null;
    }
}
