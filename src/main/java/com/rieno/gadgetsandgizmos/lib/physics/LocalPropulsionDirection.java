package com.rieno.gadgetsandgizmos.lib.physics;

import net.minecraft.world.phys.Vec3;

// Supply a propulsion actor's exact local thrust direction
public interface LocalPropulsionDirection{
    Vec3 getLocalThrustDirection();
}
