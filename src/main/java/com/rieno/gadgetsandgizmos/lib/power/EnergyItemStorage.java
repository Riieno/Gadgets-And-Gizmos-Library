package com.rieno.gadgetsandgizmos.lib.power;

import com.rieno.gadgetsandgizmos.lib.inventory.LocalResourceStorages;
import net.minecraft.world.level.block.entity.BlockEntity;

// Resolve persistent charging slots from native storage or a registered resource adapter
public interface EnergyItemStorage{
    EnergyItemInventory chargingItems();

    static EnergyItemStorage find(BlockEntity target){
        if(target instanceof EnergyItemStorage storage) return storage;
        var local = LocalResourceStorages.find(target);
        return local instanceof EnergyItemStorage storage ? storage : null;
    }
}
