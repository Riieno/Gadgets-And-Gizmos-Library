package com.rieno.gadgetsandgizmos.lib.compat.emi;

import net.neoforged.fml.ModList;

// Optional client visibility access without saving or changing the user's EMI configuration file
public final class EmiOverlayVisibility{
    private static java.lang.reflect.Field enabled;
    private static java.lang.reflect.Method recalculate;
    private static boolean initialized;

    private EmiOverlayVisibility(){}

    public static Boolean visible(){
        initialize();
        if(enabled == null) return null;
        try{ return enabled.getBoolean(null); }
        catch(ReflectiveOperationException ignored){ return null; }
    }

    public static void visible(boolean visible){
        initialize();
        if(enabled == null) return;
        try{
            if(enabled.getBoolean(null) == visible) return;
            enabled.setBoolean(null, visible);
            recalculate();
        }catch(ReflectiveOperationException ignored){}
    }

    public static void recalculate(){
        initialize();
        if(recalculate == null) return;
        try{ recalculate.invoke(null); }
        catch(ReflectiveOperationException ignored){}
    }

    private static void initialize(){
        if(initialized) return;
        initialized = true;
        if(!ModList.get().isLoaded("emi")) return;
        try{
            enabled = Class.forName("dev.emi.emi.config.EmiConfig").getField("enabled");
            recalculate = Class.forName("dev.emi.emi.screen.EmiScreenManager").getMethod("forceRecalculate");
        }catch(ReflectiveOperationException | LinkageError ignored){ enabled = null; recalculate = null; }
    }
}
