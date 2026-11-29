package com.rieno.gadgetsandgizmos.lib.util;

// Normalize progress for status packets and user interfaces
public final class ProgressValues{
    private ProgressValues(){}
    public static int percent(double val){
        return (int) Math.round(Math.max(0, Math.min(1, Double.isFinite(val) ? val : 0)) * 100);
    }
}
