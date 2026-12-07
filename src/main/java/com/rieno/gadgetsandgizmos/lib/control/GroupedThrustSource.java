package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.world.phys.Vec3;

// Present physically separate engines with one throttle as one control actuator.
public interface GroupedThrustSource{
    boolean isThrustController();
    int controlledThrustMembers();
    Vec3 controlledThrustPosition();
}
