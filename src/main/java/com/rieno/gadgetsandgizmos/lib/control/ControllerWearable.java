package com.rieno.gadgetsandgizmos.lib.control;

// Share controller bindings across glasses, goggles and compatible headwear
public interface ControllerWearable{
    default boolean isPilotHat(){ return false; }
}
