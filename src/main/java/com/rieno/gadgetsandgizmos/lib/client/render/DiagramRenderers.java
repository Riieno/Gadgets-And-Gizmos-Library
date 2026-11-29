package com.rieno.gadgetsandgizmos.lib.client.render;

import java.util.Objects;
import java.util.function.Supplier;

// Create diagrams only after a compatible backend has registered
public final class DiagramRenderers{
    private static Supplier<DiagramRenderer> factory = () -> new DiagramRenderer(){};
    private static boolean registered;
    private DiagramRenderers(){}
    public static boolean isAvailable(){ return registered; }
    public static DiagramRenderer create(){ return factory.get(); }
    public static void register(Supplier<DiagramRenderer> val){
        if(registered) throw new IllegalStateException("Diagram renderer already registered");
        factory = Objects.requireNonNull(val);
        registered = true;
    }
}
