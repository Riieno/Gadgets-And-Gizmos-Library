package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.world.level.Level;

// Capture the clicked dimension while constructing bindings, restoring nested callers afterward
public final class DimensionBindingScope implements AutoCloseable{
    private static final ThreadLocal<String> DIMENSION = new ThreadLocal<>();
    private final String previous;
    private DimensionBindingScope(Level level){ previous = DIMENSION.get(); DIMENSION.set(level.dimension().location().toString()); }
    public static DimensionBindingScope open(Level level){ return new DimensionBindingScope(level); }
    public static String current(){ String value = DIMENSION.get(); return value == null ? "" : value; }
    @Override public void close(){ if(previous == null) DIMENSION.remove(); else DIMENSION.set(previous); }
}
