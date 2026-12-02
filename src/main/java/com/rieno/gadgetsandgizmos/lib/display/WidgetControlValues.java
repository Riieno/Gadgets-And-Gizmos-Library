package com.rieno.gadgetsandgizmos.lib.display;

import net.minecraft.nbt.CompoundTag;

// Resolve an authored slider from a validated pointer fraction without accepting client-supplied values
public final class WidgetControlValues{
    private WidgetControlValues(){}
    public static double slider(CompoundTag element, double fraction){
        double min = element.getDouble("Min"), max = element.getDouble("Max"), step = element.getDouble("Step");
        if(!Double.isFinite(min)) min = 0;
        if(!Double.isFinite(max) || max <= min) max = min + 1;
        double value = min + (max - min) * Math.clamp(Double.isFinite(fraction) ? fraction : 0, 0, 1);
        if(Double.isFinite(step) && step > 0) value = min + Math.round((value - min) / step) * step;
        return Math.clamp(value, min, max);
    }
}
