package com.rieno.gadgetsandgizmos.lib.power;

import com.rieno.gadgetsandgizmos.lib.blockentity.EmbeddedBlockEntities;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.energy.IEnergyStorage;
import java.util.List;

// Expose a nominal-voltage load backed by the same input buffer used by FE automation
public interface ElectricalConsumer{
    IEnergyStorage electricalInput();
    List<? extends BlockEntity> electricalMembers();
    double requiredVoltage();
    double demandWatts();

    static ElectricalConsumer find(BlockEntity entity){ return EmbeddedBlockEntities.find(entity, ElectricalConsumer.class); }
}
