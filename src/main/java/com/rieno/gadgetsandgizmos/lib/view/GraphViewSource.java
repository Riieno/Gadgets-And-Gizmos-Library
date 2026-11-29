package com.rieno.gadgetsandgizmos.lib.view;

import com.rieno.gadgetsandgizmos.lib.graph.GraphValue;

// Configure a view sensor through graphs without depending on the block that supplies it
public interface GraphViewSource extends ControlledViewSource, RaycastViewSource{
    void configure(double length, double count, ViewRaycast.Filter filter, ViewRig.Mode mode,
                   ViewRig.Orientation orientation, double pan, double tilt, boolean autoTracking, boolean lockTarget);
    GraphValue graphValue(String port);
    ViewReference viewReference();

    // Describe the camera feed using the shared display envelope
    default net.minecraft.nbt.CompoundTag displayFrame(){
        var tag = new net.minecraft.nbt.CompoundTag();
        tag.putString("Format", "camera");
        tag.put("ViewSource", viewReference().toTag());
        tag.put("ViewControls", viewControlState().toTag());
        return tag;
    }
}
