package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.world.level.Level;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

// Notify every compatible controller when either consumer changes its display topology
public final class ControlComputers{
    private static final Set<ControlComputer> CONTROLLERS = Collections.newSetFromMap(new WeakHashMap<>());
    private ControlComputers(){}

    public static synchronized void register(ControlComputer controller){ CONTROLLERS.add(controller); }
    public static synchronized void unregister(ControlComputer controller){ CONTROLLERS.remove(controller); }
    public static synchronized void displaysChanged(Level level){
        if(level == null || level.isClientSide) return;
        for(ControlComputer controller : Set.copyOf(CONTROLLERS)){
            if(!controller.isRemoved() && controller.getLevel() != null && controller.getLevel().getServer() == level.getServer())
                controller.controlDisplaysDirty();
        }
    }
}
