package com.rieno.gadgetsandgizmos.lib.power;

import com.rieno.gadgetsandgizmos.lib.GadgetsNGizmosLibrary;
import com.rieno.gadgetsandgizmos.lib.compat.OptionalSubscriber;
import com.rieno.gadgetsandgizmos.lib.inventory.ContainerStorageNetworks;
import com.rieno.gadgetsandgizmos.lib.power.powergrid.PowerGridDeviceConnectors;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

// Release conductor snapshots and refresh loaded storage guards when world availability changes
@OptionalSubscriber(modid = GadgetsNGizmosLibrary.MOD_ID, inferDependencies = false)
public final class EnergyNetworkEvents{
    private EnergyNetworkEvents(){}

    @SubscribeEvent public static void neighbours(BlockEvent.NeighborNotifyEvent event){
        if(event.getLevel() instanceof Level level && !level.isClientSide){
            EnergyNetwork.invalidate(level, event.getPos());
            if(powerGrid()) PowerGridDeviceConnectors.invalidate(level, event.getPos());
        }
    }

    @SubscribeEvent public static void placed(BlockEvent.EntityPlaceEvent event){
        if(event.getLevel() instanceof Level level && !level.isClientSide) EnergyNetwork.invalidate(level, event.getPos());
    }

    @SubscribeEvent public static void broken(BlockEvent.BreakEvent event){
        if(event.getLevel() instanceof Level level && !level.isClientSide) EnergyNetwork.invalidate(level, event.getPos());
    }

    @SubscribeEvent public static void chunkLoaded(ChunkEvent.Load event){ changed(event.getLevel(), false); }
    @SubscribeEvent public static void chunkUnloaded(ChunkEvent.Unload event){ changed(event.getLevel(), false); }
    @SubscribeEvent public static void levelUnloaded(LevelEvent.Unload event){ changed(event.getLevel(), true); }

    private static void changed(Object world, boolean unload){
        if(world instanceof Level level && !level.isClientSide){
            var server = level.getServer();
            if(server != null && !server.isSameThread()){
                server.execute(() -> changed(world, unload));
                return;
            }
            EnergyNetwork.invalidate(level);
            ContainerStorageNetworks.invalidate();
            if(powerGrid()){
                if(unload) PowerGridDeviceConnectors.forget(level);
                else PowerGridDeviceConnectors.invalidate(level, null);
            }
        }
    }

    @SubscribeEvent public static void stopped(ServerStoppedEvent event){
        EnergyNetwork.clear();
        if(powerGrid()) PowerGridDeviceConnectors.clear();
    }

    private static boolean powerGrid(){ return com.rieno.gadgetsandgizmos.lib.compat.MixinCompatibility.isModLoaded("powergrid"); }
}
