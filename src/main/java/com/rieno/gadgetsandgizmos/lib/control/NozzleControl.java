package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.world.phys.Vec3;

// Control one independent nozzle without exposing an optional mod's block entity
public interface NozzleControl{
    String id();
    Vec3 forceDirection();
    Vec3 forcePosition();
    double maximumThrust();
    double currentThrust();
    boolean active();
    void apply(double throttle);
    void restore();
}
