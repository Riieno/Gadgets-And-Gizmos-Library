package com.rieno.gadgetsandgizmos.lib.view;

import com.rieno.gadgetsandgizmos.lib.graph.GraphInputDefaults;
import com.rieno.gadgetsandgizmos.lib.graph.GraphModel;
import com.rieno.gadgetsandgizmos.lib.graph.GraphValue;
import net.minecraft.nbt.CompoundTag;

import java.util.Collection;

// Keep legacy camera filter modes readable without showing a second selector on new nodes
public final class GraphViewFilters{
    public static final String LEGACY_MODE_PORT = "filter_type";
    private GraphViewFilters(){}

    public static ViewRaycast.Filter read(CompoundTag data, GraphValue entries){
        return ViewRaycast.Filter.fromValue(entries,
                "allowlist".equalsIgnoreCase(GraphInputDefaults.text(data, LEGACY_MODE_PORT, "blacklist")));
    }

    // A retained legacy wire takes precedence over its saved literal
    public static ViewRaycast.Filter read(CompoundTag data, GraphValue entries, GraphValue legacyMode){
        String mode = legacyMode.asString();
        if(!data.getCompound("DynamicInputs").contains(LEGACY_MODE_PORT)
                && !"allowlist".equalsIgnoreCase(mode) && !"blacklist".equalsIgnoreCase(mode))
            mode = GraphInputDefaults.text(data, LEGACY_MODE_PORT, "blacklist");
        return ViewRaycast.Filter.fromValue(entries, "allowlist".equalsIgnoreCase(mode));
    }

    // Preserve existing mode wires while omitting this retired input from unwired nodes
    public static void retainLegacyInput(String nodeId, CompoundTag data, Collection<? extends GraphModel.Edge> edges){
        boolean connected = edges.stream().anyMatch(edge -> nodeId.equals(edge.toNode()) && LEGACY_MODE_PORT.equals(edge.toPort()));
        CompoundTag inputs = data.getCompound("DynamicInputs");
        if(connected) inputs.putString(LEGACY_MODE_PORT, "string");
        else inputs.remove(LEGACY_MODE_PORT);
        if(inputs.isEmpty()) data.remove("DynamicInputs");
        else data.put("DynamicInputs", inputs);
    }
}
