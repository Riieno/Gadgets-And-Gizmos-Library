package com.rieno.gadgetsandgizmos.lib.kinetics;

// Convert a total SU budget into Create's capacity per RPM
public final class KineticStressCapacity{
    // Prevent construction
    private KineticStressCapacity(){}

    // Keep the total independent of the source's signed RPM
    public static float forTotal(float stressUnits, float generatedRpm){
        if(!Float.isFinite(stressUnits) || !Float.isFinite(generatedRpm)
                || stressUnits <= 0.0F || Math.abs(generatedRpm) <= 1.0E-3F) return 0.0F;
        float capacity = stressUnits / Math.abs(generatedRpm);
        return Float.isFinite(capacity) ? capacity : 0.0F;
    }
}
