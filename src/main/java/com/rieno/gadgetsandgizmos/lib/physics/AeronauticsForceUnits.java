package com.rieno.gadgetsandgizmos.lib.physics;

import com.rieno.gadgetsandgizmos.lib.GadgetsNGizmosLibrary;
import com.rieno.gadgetsandgizmos.lib.compat.OptionalSubscriber;
import dev.eriksonn.aeronautics.data.AeroLang;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;

// Use native unit names only when Aeronautics is installed
@OptionalSubscriber(modid = GadgetsNGizmosLibrary.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class AeronauticsForceUnits{
    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent evt){
        evt.enqueueWork(() -> ForceUnits.register(val -> AeroLang.pixelNewton(val).component(),
                val -> AeroLang.kilopixelGram(val).component()));
    }
}
