package com.rieno.gadgetsandgizmos.lib.client.render;

import com.rieno.gadgetsandgizmos.lib.GadgetsNGizmosLibrary;
import com.rieno.gadgetsandgizmos.lib.compat.OptionalSubscriber;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

// Install hosted diagrams only when their complete native module is available
@OptionalSubscriber(modid = GadgetsNGizmosLibrary.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class SimulatedDiagramIntegration{
    @SubscribeEvent
    public static void setup(FMLClientSetupEvent evt){
        evt.enqueueWork(() -> DiagramRenderers.register(SimulatedDiagramMiniRenderer::new));
    }
}
