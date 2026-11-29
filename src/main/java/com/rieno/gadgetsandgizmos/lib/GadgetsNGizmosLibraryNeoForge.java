package com.rieno.gadgetsandgizmos.lib;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.rieno.gadgetsandgizmos.lib.compat.OptionalModules;
import com.rieno.gadgetsandgizmos.lib.config.GadgetsNGizmosLibraryConfigs;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;

// Load library configuration and Sable residency on NeoForge
@Mod(GadgetsNGizmosLibrary.MOD_ID)
public final class GadgetsNGizmosLibraryNeoForge {
    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        PRELOAD / SETUP
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Initialize the Gadgets & Gizmos library on NeoForge
    public GadgetsNGizmosLibraryNeoForge(IEventBus modEventBus, ModContainer modContainer) {
        com.rieno.gadgetsandgizmos.lib.config.ConfigScreenLabels.register(GadgetsNGizmosLibrary.MOD_ID);
        // The standalone Guided Tutorials mod runs tutorials when installed, using this library as its preferred backend
        if(!net.neoforged.fml.ModList.get().isLoaded("guidedtutorials")) com.rieno.gadgetsandgizmos.lib.tutorial.TutorialData.register(modEventBus);
        // Available either way; Guided Tutorials takes resets over when it owns the history
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(com.rieno.gadgetsandgizmos.lib.tutorial.TutorialCommands::register);
        com.rieno.gadgetsandgizmos.lib.color.ColorEffectParticles.register(modEventBus);
        GadgetsNGizmosLibraryConfigs.register(modContainer);
        OptionalModules.invoke("com.rieno.gadgetsandgizmos.lib.discovery.SableSubLevelResidency", "bootstrap");
        OptionalModules.invoke("com.rieno.gadgetsandgizmos.lib.physics.SableWorldSpaces", "register");
        OptionalModules.invoke("com.rieno.gadgetsandgizmos.lib.physics.SableBlockTracking", "register");
        OptionalModules.invoke("com.rieno.gadgetsandgizmos.lib.create.control.CreateWirelessSignals", "register");
        OptionalModules.invoke("com.rieno.gadgetsandgizmos.lib.create.KineticBlockStateUpdates", "register");
        OptionalModules.invoke("com.rieno.gadgetsandgizmos.lib.create.CreateStorageIdentity", "register");
        OptionalModules.invoke("com.rieno.gadgetsandgizmos.lib.item.TimedItemTransformations", "register");
        OptionalModules.registerSubscribers(modEventBus, false);
        NeoForge.EVENT_BUS.addListener(GadgetsNGizmosLibraryNeoForge::onTagsUpdated);
        NeoForge.EVENT_BUS.addListener(GadgetsNGizmosLibraryNeoForge::onServerStarted);
        NeoForge.EVENT_BUS.addListener(GadgetsNGizmosLibraryNeoForge::onServerStopped);
        NeoForge.EVENT_BUS.addListener(GadgetsNGizmosLibraryNeoForge::onPlayerLoggedOut);
        NeoForge.EVENT_BUS.addListener(GadgetsNGizmosLibraryNeoForge::onChunkUnloaded);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST,
                GadgetsNGizmosLibraryNeoForge::onServerTick);
    }

    // Drop resolved tag members whenever datapacks update them
    private static void onTagsUpdated(TagsUpdatedEvent evt){
        OptionalModules.invoke("com.rieno.gadgetsandgizmos.lib.worker.WorkerRecipeCatalog", "invalidate");
    }

    // Warm the worker recipe graph across ticks after recipes and tags finish loading
    private static void onServerStarted(ServerStartedEvent evt){
        OptionalModules.invoke("com.rieno.gadgetsandgizmos.lib.worker.WorkerRecipeCatalog", "prepareLookup", evt.getServer().overworld());
    }

    // Do not retain recipe managers from stopped worlds
    private static void onServerStopped(ServerStoppedEvent evt){
        com.rieno.gadgetsandgizmos.lib.control.BlockSignalOverrides.clearAll();
        OptionalModules.invoke("com.rieno.gadgetsandgizmos.lib.worker.WorkerRecipeCatalog", "invalidate");
        OptionalModules.invoke("com.rieno.gadgetsandgizmos.lib.access.ProtectionBypass", "clear", evt.getServer());
        OptionalModules.invoke("com.rieno.gadgetsandgizmos.lib.inventory.ContainerStorageNetworks", "clear", evt.getServer());
        OptionalModules.invoke("com.rieno.gadgetsandgizmos.lib.network.BlockEntityDataSync", "clear", evt.getServer());
        OptionalModules.invoke("com.rieno.gadgetsandgizmos.lib.network.PayloadTransferChannel", "clear", evt.getServer());
    }

    // Reconnecting players must enable the bypass again
    private static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent evt){
        if(evt.getEntity() instanceof ServerPlayer player){
            OptionalModules.invoke("com.rieno.gadgetsandgizmos.lib.access.ProtectionBypass", "clear", player);
            OptionalModules.invoke("com.rieno.gadgetsandgizmos.lib.network.PayloadTransferChannel", "clear", player.connection.getConnection());
        }
    }

    // Reject cached storage access before a world or Sable plot chunk unloads
    private static void onChunkUnloaded(ChunkEvent.Unload evt){
        if(!evt.getLevel().isClientSide()) OptionalModules.invoke("com.rieno.gadgetsandgizmos.lib.inventory.ContainerStorageNetworks", "invalidate");
    }

    // Coalesce state changes without delaying them beyond the issuing server tick
    private static void onServerTick(ServerTickEvent.Post evt){
        OptionalModules.invoke("com.rieno.gadgetsandgizmos.lib.network.BlockEntityDataSync", "flush", evt.getServer());
        OptionalModules.invoke("com.rieno.gadgetsandgizmos.lib.network.PayloadTransferChannel", "flush", evt.getServer());
    }
}
