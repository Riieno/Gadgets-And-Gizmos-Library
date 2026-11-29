package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.world.level.Level;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

// Release a controller's signals on every compatible plane in the same server
public final class ControllerLinkerPlanes{
    private static final Set<ControllerLinkerPlane> PLANES = Collections.newSetFromMap(new WeakHashMap<>());
    private ControllerLinkerPlanes(){}
    public static synchronized void register(ControllerLinkerPlane plane){ PLANES.add(plane); }
    public static synchronized void unregister(ControllerLinkerPlane plane){ PLANES.remove(plane); }
    public static synchronized boolean clearSource(Level level, String sourceId){
        if(level == null || level.isClientSide || sourceId == null || sourceId.isBlank()) return false;
        boolean changed = false;
        for(var plane : Set.copyOf(PLANES)){
            var be = plane.planeBlockEntity();
            if(be.isRemoved() || be.getLevel() == null || be.getLevel().getServer() != level.getServer()) continue;
            changed |= plane.clearSource(sourceId);
        }
        return changed;
    }
}
