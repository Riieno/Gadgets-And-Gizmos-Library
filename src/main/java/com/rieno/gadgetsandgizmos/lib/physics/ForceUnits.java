package com.rieno.gadgetsandgizmos.lib.physics;

import net.minecraft.network.chat.Component;
import java.util.Locale;
import java.util.function.DoubleFunction;

// Format force telemetry while the native unit formatter remains optional
public final class ForceUnits{
    private static DoubleFunction<Component> thrust = val -> Component.literal(String.format(Locale.ROOT, "%,.1f N", val));
    private static DoubleFunction<Component> lift = val -> Component.literal(String.format(Locale.ROOT, "%,.1f kg", val));
    private static boolean registered;
    private ForceUnits(){}
    public static Component thrust(double val){ return thrust.apply(val); }
    public static Component lift(double val){ return lift.apply(val); }
    public static void register(DoubleFunction<Component> force, DoubleFunction<Component> mass){
        if(registered) throw new IllegalStateException("Force units already registered");
        thrust = java.util.Objects.requireNonNull(force);
        lift = java.util.Objects.requireNonNull(mass);
        registered = true;
    }
}
