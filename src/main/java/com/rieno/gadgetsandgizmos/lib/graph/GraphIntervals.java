package com.rieno.gadgetsandgizmos.lib.graph;

// Bound automatic pulse frequency independently of graph input validation.
public final class GraphIntervals{
    public static final int MIN_PERIOD_TICKS = 8;
    private GraphIntervals(){}
    public static int period(double requested){
        return Double.isNaN(requested) ? MIN_PERIOD_TICKS : Math.max(MIN_PERIOD_TICKS, (int)requested);
    }
    public static boolean due(long tick, double requested){ return Math.floorMod(tick, period(requested)) == 0; }
}
