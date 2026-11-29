package com.rieno.gadgetsandgizmos.lib.navigation;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import net.minecraft.world.phys.Vec3;

// Find a higher cruising altitude where a blocked aircraft can carry on toward its destination
public final class CruiseAltitudeEscape{
    private CruiseAltitudeEscape(){}

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        FUNCTIONS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Climb in fixed steps until a level leg toward the target is clear, staying under the measured ceiling
    public static Plan find(Vec3 position, Vec3 target, double maximumClimb, double step,
                            double requiredTravel, ClearanceProbe probe){
        if(!finite(position) || !finite(target) || probe == null) return Plan.NONE;
        double climbStep = Math.max(0.5D, finiteOr(step, 4.0D));
        double limit = Math.max(0.0D, finiteOr(maximumClimb, 0.0D));
        if(limit < climbStep) return Plan.NONE;
        Vec3 horizontal = new Vec3(target.x - position.x, 0.0D, target.z - position.z);
        double length = horizontal.length();
        if(length <= 1.0E-6D) return Plan.NONE;
        Vec3 direction = horizontal.scale(1.0D / length);
        double travel = Math.min(length, Math.max(climbStep, finiteOr(requiredTravel, length)));
        double ceiling = Math.min(limit, Math.max(0.0D, probe.clearance(position, new Vec3(0.0D, 1.0D, 0.0D), limit)));
        for(double climb = climbStep; climb <= ceiling + 1.0E-6D; climb += climbStep){
            Vec3 level = position.add(0.0D, climb, 0.0D);
            if(probe.clearance(level, direction, travel) >= travel - 1.0E-3D) return new Plan(true, level, level.y);
        }
        return Plan.NONE;
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        HELPERS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    private static boolean finite(Vec3 val){
        return val != null && Double.isFinite(val.x) && Double.isFinite(val.y) && Double.isFinite(val.z);
    }

    private static double finiteOr(double val, double fallback){
        return Double.isFinite(val) ? val : fallback;
    }

    // Measure how far a hull starting at a point can travel in one direction
    public interface ClearanceProbe{
        double clearance(Vec3 start, Vec3 direction, double range);
    }

    // Selected climb point and the cruising altitude to hold
    public record Plan(boolean found, Vec3 climbTarget, double altitude){
        public static final Plan NONE = new Plan(false, Vec3.ZERO, 0.0D);
    }
}
