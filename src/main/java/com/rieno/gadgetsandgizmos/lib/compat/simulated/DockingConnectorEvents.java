package com.rieno.gadgetsandgizmos.lib.compat.simulated;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

// Let each controller consumer close its entrances before a native connector releases its joint
public final class DockingConnectorEvents{
    private static final Map<ResourceLocation, Consumer<BlockEntity>> BEFORE_UNDOCK = new ConcurrentHashMap<>();

    private DockingConnectorEvents(){}

    public static void registerBeforeUndock(ResourceLocation owner, Consumer<BlockEntity> listener){
        if(BEFORE_UNDOCK.putIfAbsent(owner, listener) != null) throw new IllegalArgumentException("Duplicate docking listener: " + owner);
    }

    public static void beforeUndock(BlockEntity connector){ BEFORE_UNDOCK.values().forEach(listener -> listener.accept(connector)); }
}
