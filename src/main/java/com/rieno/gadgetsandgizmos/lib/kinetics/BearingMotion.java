package com.rieno.gadgetsandgizmos.lib.kinetics;

// Bound a combined two-axis tilt step by angular speed and elapsed time
public final class BearingMotion{
    public static final double DEFAULT_TILT_SPEED = 3600;
    public static final double MAX_TILT_SPEED = 360000;
    private BearingMotion(){}
    public static double rateFraction(double deltaX, double deltaZ, double degreesPerSecond, double seconds){
        return stepFraction(deltaX, deltaZ, 1, degreesPerSecond, seconds);
    }
    public static double stepFraction(double deltaX, double deltaZ, double blend, double degreesPerSecond, double seconds){
        if(!Double.isFinite(deltaX) || !Double.isFinite(deltaZ) || !Double.isFinite(blend)
                || !Double.isFinite(degreesPerSecond) || !Double.isFinite(seconds) || degreesPerSecond < 0 || seconds < 0)
            throw new IllegalArgumentException("Finite nonnegative tilt timing and speed are required");
        double error = Math.hypot(deltaX, deltaZ);
        return error == 0 ? 0 : Math.min(Math.max(0, Math.min(1, blend)), degreesPerSecond * seconds / error);
    }
}
