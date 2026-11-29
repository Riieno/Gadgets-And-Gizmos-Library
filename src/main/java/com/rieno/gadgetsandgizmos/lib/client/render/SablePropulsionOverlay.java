package com.rieno.gadgetsandgizmos.lib.client.render;

import com.rieno.gadgetsandgizmos.lib.client.render.BlockTelemetryOverlays;
import com.rieno.gadgetsandgizmos.lib.physics.ForceUnits;
import com.rieno.gadgetsandgizmos.lib.compat.OptionalSubscriber;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import java.util.List;
import dev.ryanhcode.sable.api.block.propeller.BlockEntityPropeller;

// Register native look-at telemetry without making it part of the core HUD class
@OptionalSubscriber(modid = "gadgetsngizmos", value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class SablePropulsionOverlay{
    @SubscribeEvent
    public static void setup(FMLClientSetupEvent evt){
        evt.enqueueWork(() -> BlockTelemetryOverlays.register(ResourceLocation.fromNamespaceAndPath("gadgetsngizmos", "propulsion"), (blockEntity, namespace) -> {
            if (blockEntity instanceof BlockEntityPropeller propeller) {
            return List.of(
                Component.translatable(namespace + ".physics_goggles.propulsion"),
                Component.translatable(namespace + ".physics_goggles.thrust",
                    ForceUnits.thrust(Math.abs(propeller.getScaledThrust()))),
                Component.translatable(namespace + ".physics_goggles.airflow", format(propeller.getAirflow())),
                Component.translatable(namespace + ".physics_goggles.air_pressure", format(propeller.getCurrentAirPressure())));
            }
            return List.of();
        }));
    }
    private static String vectorString(Vec3 vec){ return String.format(java.util.Locale.ROOT, "%.2f, %.2f, %.2f", vec.x, vec.y, vec.z); }
    private static String format(double val){ return String.format(java.util.Locale.ROOT, "%.2f", val); }
}
