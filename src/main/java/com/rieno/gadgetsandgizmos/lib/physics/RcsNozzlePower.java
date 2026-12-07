package com.rieno.gadgetsandgizmos.lib.physics;

/** Resolve available thrust for shaft, pressure, and self-powered RCS nozzles. */
public final class RcsNozzlePower {
    private RcsNozzlePower() {}

    public static double fromShaft(double rpm, double fullThrust, double fullPowerRpm) {
        if (!Double.isFinite(rpm) || !Double.isFinite(fullThrust) || fullThrust <= 0.0D
                || !Double.isFinite(fullPowerRpm) || fullPowerRpm <= 0.0D) return 0.0D;
        return fullThrust * Math.min(1.0D, Math.abs(rpm) / fullPowerRpm);
    }

    // Sum independent nozzle loads as Create's stress impact per RPM
    public static double stressImpact(double rpm, double maxSuPerNozzle, double fullPowerRpm, double... powers){
        if(!Double.isFinite(rpm) || !Double.isFinite(maxSuPerNozzle) || maxSuPerNozzle <= 0
                || !Double.isFinite(fullPowerRpm) || fullPowerRpm <= 0 || powers == null) return 0;
        double load = 0;
        for(double power : powers) if(Double.isFinite(power)) load += Math.clamp(power, 0, 1);
        return maxSuPerNozzle * load / Math.max(fullPowerRpm, Math.abs(rpm));
    }

    // Report one nozzle's actual SU at the current input speed
    public static double stressUnits(double rpm, double power, double maxSuPerNozzle, double fullPowerRpm){
        return Double.isFinite(rpm) ? stressImpact(rpm, maxSuPerNozzle, fullPowerRpm, power) * Math.abs(rpm) : 0;
    }

    public static double available(boolean selfPowered, boolean pressureTankConnected,
                                   boolean pressureTankSupplied, double rpm,
                                   double fullThrust, double fullPowerRpm) {
        if (!Double.isFinite(fullThrust) || fullThrust <= 0.0D) return 0.0D;
        if (selfPowered) return fullThrust;
        if (pressureTankConnected) return pressureTankSupplied ? fullThrust : 0.0D;
        return fromShaft(rpm, fullThrust, fullPowerRpm);
    }
}
