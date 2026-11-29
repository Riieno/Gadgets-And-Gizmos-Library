package com.rieno.gadgetsandgizmos.lib.create;

import com.rieno.gadgetsandgizmos.lib.GadgetsNGizmosLibrary;
import com.rieno.gadgetsandgizmos.lib.block.BlockStateUpdates;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.resources.ResourceLocation;

// Detach old kinetic state before notifying consumers of the replacement state
public final class KineticBlockStateUpdates{
    private KineticBlockStateUpdates(){}
    public static void register(){
        BlockStateUpdates.register(ResourceLocation.fromNamespaceAndPath(GadgetsNGizmosLibrary.MOD_ID, "create"), (level, pos, state, flags) -> {
            var kinetic = level.getBlockEntity(pos) instanceof KineticBlockEntity target ? target : null;
            if(kinetic != null && !level.isClientSide) kinetic.detachKinetics();
            boolean changed = level.setBlock(pos, state, flags);
            if(kinetic != null && !level.isClientSide && !kinetic.isRemoved()){
                kinetic.attachKinetics(); kinetic.setChanged(); kinetic.sendData();
            }
            return changed;
        });
    }
}
