package com.rieno.gadgetsandgizmos.lib.graph;

import net.minecraft.resources.ResourceLocation;
import java.util.Map;

// Expose operating telemetry without tying graph runtimes to a concrete controller
public final class ComputeThermalNodes{
    public interface Source{ Map<String, Object> computeThermalTelemetry(); }
    public static final GraphServiceKey<Source> SERVICE = new GraphServiceKey<>(
            ResourceLocation.fromNamespaceAndPath("gadgetsngizmos", "compute_thermal_stats"), Source.class);
    private ComputeThermalNodes(){}
    public static Map<String, GraphValue> execute(GraphExecutionContext context, Map<String, GraphValue> inputs){
        var data = context.service(SERVICE).map(Source::computeThermalTelemetry).orElse(Map.of());
        return Map.of("temperature", GraphValue.number(((Number)data.getOrDefault("temperature", 20D)).doubleValue()),
                "overclocked", GraphValue.bool(Boolean.TRUE.equals(data.get("overclocked"))),
                "thermal_shutdown", GraphValue.bool(Boolean.TRUE.equals(data.get("thermal_shutdown"))),
                "energy_per_tick", GraphValue.number(((Number)data.getOrDefault("energy_per_tick", 0)).doubleValue()));
    }
}
