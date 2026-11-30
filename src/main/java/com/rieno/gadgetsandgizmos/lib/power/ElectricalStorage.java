package com.rieno.gadgetsandgizmos.lib.power;

import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.List;

// Bind optional electrical converters to one shared energy store and physical attachment faces
public interface ElectricalStorage{
    LongEnergyStorage electricalStorage();
    List<? extends BlockEntity> electricalMembers();
    ConnectorOutputLimits connectorOutputLimits();

    static ElectricalStorage find(BlockEntity target){
        if(target instanceof ElectricalStorage storage) return storage;
        var local = com.rieno.gadgetsandgizmos.lib.inventory.LocalResourceStorages.find(target);
        return local instanceof ElectricalStorage storage ? storage : null;
    }

    // Save physical connector settings through the owning block or attachment
    default void electricalChanged(){
        if(this instanceof BlockEntity target) target.setChanged();
    }
}
