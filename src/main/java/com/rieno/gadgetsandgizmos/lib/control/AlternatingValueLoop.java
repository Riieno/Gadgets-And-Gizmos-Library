package com.rieno.gadgetsandgizmos.lib.control;

// Recognize two recurring values with independently timed dwell periods
public final class AlternatingValueLoop{
    private final int requiredReversals;
    // How far a sample may stray from an endpoint, and a dwell from its last period, and still count
    private final double valueTolerance;
    private final long timingTolerance;
    // Endpoints and timing belong to one uninterrupted sampled stream
    private double first = Double.NaN;
    private double second = Double.NaN;
    private double current;
    private long lastObservation = Long.MIN_VALUE;
    private long lastChange;
    private long firstDuration;
    private long secondDuration;
    private int reversals;

    // Require repeated transitions with exact values and timing before reporting a loop
    public AlternatingValueLoop(int requiredReversals){
        this(requiredReversals, 0.0D, 0L);
    }

    // Allow small drift, such as angles with rounding noise or a source whose period wanders by a tick
    public AlternatingValueLoop(int requiredReversals, double valueTolerance, long timingTolerance){
        if(requiredReversals < 4) throw new IllegalArgumentException("At least four reversals are required");
        if(!(valueTolerance >= 0.0D) || timingTolerance < 0L) throw new IllegalArgumentException("Tolerances cannot be negative");
        this.requiredReversals = requiredReversals;
        this.valueTolerance = valueTolerance;
        this.timingTolerance = timingTolerance;
    }

    // Sample once per tick; repeated assignments do not count as transitions
    public boolean observe(long tick, double value){
        if(!Double.isFinite(value)){
            clear();
            return false;
        }
        if(lastObservation == Long.MIN_VALUE || tick < lastObservation || tick - lastObservation > 1){
            start(tick, value);
            return false;
        }
        lastObservation = tick;
        long elapsed = tick - lastChange;
        long duration = current == first ? firstDuration : secondDuration;
        if(same(value, current)){
            if(duration > 0 && elapsed > duration + timingTolerance) start(tick, value);
            return reversals >= requiredReversals;
        }
        if(elapsed <= 0 || (!Double.isNaN(second) && !same(value, first) && !same(value, second))
                || (duration > 0 && Math.abs(elapsed - duration) > timingTolerance)){
            start(tick, value);
            return false;
        }
        if(Double.isNaN(second)) second = value;
        if(current == first) firstDuration = elapsed;
        else secondDuration = elapsed;
        // Snap to the stored endpoint so drift cannot walk the pair away from its first values
        current = same(value, first) ? first : second;
        lastChange = tick;
        reversals = Math.min(requiredReversals, reversals + 1);
        return reversals >= requiredReversals;
    }

    // Discard progress after stopping or unloading a source
    public void clear(){
        first = second = Double.NaN;
        lastObservation = Long.MIN_VALUE;
        firstDuration = secondDuration = 0;
        reversals = 0;
    }

    private boolean same(double a, double b){
        return Math.abs(a - b) <= valueTolerance;
    }

    // Begin a fresh pair at the current sample
    private void start(long tick, double value){
        clear();
        first = current = value;
        lastObservation = lastChange = tick;
    }
}
