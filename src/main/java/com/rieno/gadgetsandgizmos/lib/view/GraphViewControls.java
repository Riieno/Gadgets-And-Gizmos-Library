package com.rieno.gadgetsandgizmos.lib.view;

import com.rieno.gadgetsandgizmos.lib.graph.GraphPortOrder;
import com.rieno.gadgetsandgizmos.lib.graph.GraphValue;
import net.minecraft.nbt.CompoundTag;

import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

// Share absolute camera controls between graph hosts
public final class GraphViewControls{
    private GraphViewControls(){}

    public static Map<String, String> inputs(){
        return GraphPortOrder.ports("mode", "string", "orientation_mode", "string", "pan", "number",
                "tilt", "number", "fov", "number", "flashlight", "boolean", "auto_tracking", "boolean",
                "lock_target", "boolean", "max_ray_length", "number", "rays_per_second", "number", "filter", "any");
    }

    public static void apply(GraphViewSource source, CompoundTag settings, Function<String, GraphValue> input){
        ViewRig.Mode mode;
        ViewRig.Orientation orientation;
        try{ mode = ViewRig.Mode.valueOf(input.apply("mode").asString().toUpperCase(Locale.ROOT)); }
        catch(IllegalArgumentException err){ mode = ViewRig.Mode.MANUAL; }
        try{ orientation = ViewRig.Orientation.valueOf(input.apply("orientation_mode").asString().toUpperCase(Locale.ROOT)); }
        catch(IllegalArgumentException err){ orientation = ViewRig.Orientation.LOCAL; }
        boolean tracking = input.apply("auto_tracking").asBoolean();
        boolean lock = input.apply("lock_target").asBoolean();
        source.configure(input.apply("max_ray_length").asNumber(), input.apply("rays_per_second").asNumber(),
                GraphViewFilters.read(settings, input.apply("filter"), input.apply("filter_type")),
                mode, orientation, input.apply("pan").asNumber(), input.apply("tilt").asNumber(), tracking, lock);
        source.applyViewSettings(new ViewControlState(mode, input.apply("fov").asNumber(),
                input.apply("flashlight").asBoolean(), tracking, lock));
    }
}
