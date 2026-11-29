package com.rieno.gadgetsandgizmos.lib.scm;

// Hold a slow actuator's output where its averaged demand settles instead of dropping to zero between corrections
public final class ScmIntegratingControl{
    private ScmIntegratingControl(){}

    // Accumulate a signed demand into a retained output level between 0 and 1
    public static double integral(double previous, double signedDemand, double rate){
        double prev = finite(previous);
        double step = finite(signedDemand) * Math.max(0.0D, finite(rate));
        return Math.clamp(prev + step, 0.0D, 1.0D);
    }

    // Accumulate a signed demand while bleeding off a share of the level each tick, so the level cannot wind up
    public static double integral(double previous, double signedDemand, double rate, double leak){
        double kept = finite(previous) * (1.0D - Math.clamp(finite(leak), 0.0D, 1.0D));
        return integral(kept, signedDemand, rate);
    }

    // Combine the retained level with an immediate correction so the actuator reacts before the level catches up
    public static double output(double integral, double signedDemand, double proportional){
        return Math.clamp(finite(integral) + finite(signedDemand) * Math.max(0.0D, finite(proportional)), 0.0D, 1.0D);
    }

    // Accumulate a signed demand into one level between -1 and 1 for an axis whose two sides share a single control
    public static double signedIntegral(double previous, double signedDemand, double rate, double leak){
        double kept = finite(previous) * (1.0D - Math.clamp(finite(leak), 0.0D, 1.0D));
        return Math.clamp(kept + finite(signedDemand) * Math.max(0.0D, finite(rate)), -1.0D, 1.0D);
    }

    // Combine a signed level with an immediate correction, keeping the result between -1 and 1
    public static double signedOutput(double integral, double signedDemand, double proportional){
        return Math.clamp(finite(integral) + finite(signedDemand) * Math.max(0.0D, finite(proportional)), -1.0D, 1.0D);
    }

    private static double finite(double val){ return Double.isFinite(val) ? val : 0.0D; }
}
