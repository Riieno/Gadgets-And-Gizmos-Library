package com.rieno.gadgetsandgizmos.lib.client.view;

import com.rieno.gadgetsandgizmos.lib.GadgetsNGizmosLibrary;
import com.rieno.gadgetsandgizmos.lib.compat.OptionalSubscriber;
import com.rieno.gadgetsandgizmos.lib.client.render.SubLevelClientRenderApi;
import com.rieno.gadgetsandgizmos.lib.view.SableViewTransforms;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

// Keep interpolated native poses outside the vanilla remote-view client
@OptionalSubscriber(modid = GadgetsNGizmosLibrary.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class SableViewClient{
    @SubscribeEvent
    public static void setup(FMLClientSetupEvent evt){
        evt.enqueueWork(() -> {
            ViewSceneRenderer.register(new SableViewSceneRenderer());
            SableViewTransforms.registerClientPoses((body, tick) -> body instanceof ClientSubLevel client
                ? SubLevelClientRenderApi.interpolatedPose(client, tick) : body.logicalPose());
        });
    }
}
