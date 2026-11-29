package com.rieno.gadgetsandgizmos.lib.discovery;

import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// Let consumers classify their own registered blocks without adding content IDs to the library
public final class ControllerDiscoveryRegistry{
    private static final Map<ResourceLocation, ControllerDiscoveryKind> KINDS = new ConcurrentHashMap<>();
    private ControllerDiscoveryRegistry(){}

    public static void register(ResourceLocation block, ControllerDiscoveryKind kind){
        java.util.Objects.requireNonNull(block);
        java.util.Objects.requireNonNull(kind);
        if(KINDS.putIfAbsent(block, kind) != null) throw new IllegalArgumentException("Discovery kind already registered: " + block);
    }

    public static @org.jetbrains.annotations.Nullable ControllerDiscoveryKind kind(ResourceLocation block){ return KINDS.get(block); }
}
