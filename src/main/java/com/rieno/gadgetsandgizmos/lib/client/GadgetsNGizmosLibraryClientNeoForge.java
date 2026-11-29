package com.rieno.gadgetsandgizmos.lib.client;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.rieno.gadgetsandgizmos.lib.GadgetsNGizmosLibrary;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

// Load library render resources only on a physical client
@Mod(value = GadgetsNGizmosLibrary.MOD_ID, dist = Dist.CLIENT)
public final class GadgetsNGizmosLibraryClientNeoForge {
    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        PRELOAD / SETUP
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Initialize the Gadgets & Gizmos library client
    public GadgetsNGizmosLibraryClientNeoForge(IEventBus modEventBus) {
        modEventBus.addListener((net.neoforged.fml.event.lifecycle.FMLClientSetupEvent evt) ->
                net.neoforged.fml.ModList.get().getModContainerById(GadgetsNGizmosLibrary.MOD_ID).orElseThrow()
                        .registerExtensionPoint(net.neoforged.neoforge.client.gui.IConfigScreenFactory.class,
                                (container, parent) -> com.rieno.gadgetsandgizmos.lib.client.render.GuiTextShadows.manage(
                                        new net.neoforged.neoforge.client.gui.ConfigurationScreen(container, parent))));
        modEventBus.addListener(com.rieno.gadgetsandgizmos.lib.client.render.ModelParts::registerModels);
        com.rieno.gadgetsandgizmos.lib.compat.OptionalModules.registerSubscribers(modEventBus, true);
        com.rieno.gadgetsandgizmos.lib.compat.OptionalModules.invoke(
                "com.rieno.gadgetsandgizmos.lib.client.GadgetsNGizmosLibraryClientBootstrap", "register", modEventBus);
    }
}
