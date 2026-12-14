package com.rieno.gadgetsandgizmos.lib.scm;

import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;

// Exercise live feedback and physical lift allocation with unsupported motion and heavy payloads
public final class ScmNavigationRegressionChecks{
    private static final double DT = 0.05D;
    private static final double GRAVITY = 9.81D;
    private static final List<String> failures = new ArrayList<>();

    private ScmNavigationRegressionChecks(){}

    public static void main(String[] args){
        run("Climb survives unsupported lateral drift", ScmNavigationRegressionChecks::climbWithDrift);
        run("Heavy ship reaches height with limited spare lift", ScmNavigationRegressionChecks::heavyShipCapture);
        run("Feasible diagonal feedback remains unchanged", ScmNavigationRegressionChecks::feasibleDiagonal);
        run("Descent uses available hover-throttle reduction", ScmNavigationRegressionChecks::descent);
        run("Unavailable axes do not gain invented thrust", ScmNavigationRegressionChecks::unavailableAxis);
        run("Precision-only capacity cannot erase a small climb", ScmNavigationRegressionChecks::precisionLift);
        if(!failures.isEmpty()) throw new AssertionError(String.join("\n", failures));
        System.out.println("All SCM navigation regression checks passed.");
    }

    private static ScmAdaptiveStateModel liftModel(){
        return ScmAdaptiveStateModel.sample(List.of(
                new ScmAdaptiveStateModel.Actuator(new Vec3(0, 12, 0), Vec3.ZERO, GRAVITY / 12)),
                DT, 0.2D, 0.05D, 64.0D);
    }

    private static void climbWithDrift(){
        var model = liftModel();
        Vec3 desired = new Vec3(0, 0.5D, 0);
        Vec3 current = new Vec3(0.3D, 0, 0);
        Vec3 result = model.linearVelocityFeedback(desired, current, 0.2D);
        require(result.y > 0, "Available upward thrust was discarded with unavailable lateral correction: " + result);
        require(Math.abs(result.x) < 1.0E-12D, "Unsupported sideways thrust was invented");
        require(result.y <= model.authority(new Vec3(0, 1, 0), false, true) + 1.0E-9D,
                "Upward correction exceeded live authority");
    }

    private static void heavyShipCapture(){
        var model = liftModel();
        double mass = 20_000D;
        double maximumThrust = 12 * mass;
        double position = -4, velocity = 0;
        for(int tick = 0; tick < 1_200; tick++){
            double targetVelocity = Math.clamp(-position * 0.75D, -0.8D, 0.8D);
            Vec3 correction = model.linearVelocityFeedback(new Vec3(0, targetVelocity, 0),
                    new Vec3(0.3D, velocity, 0), 0.2D);
            double thrust = Math.clamp(mass * (GRAVITY + correction.y), 0, maximumThrust);
            velocity += (thrust / mass - GRAVITY) * DT;
            position += velocity * DT;
        }
        require(Math.abs(position) < 0.03D && Math.abs(velocity) < 0.01D,
                "Heavy connector stayed below target: error=" + -position + ", speed=" + velocity);
    }

    private static void feasibleDiagonal(){
        List<ScmAdaptiveStateModel.Actuator> units = new ArrayList<>();
        for(Vec3 axis : List.of(new Vec3(1, 0, 0), new Vec3(0, 1, 0), new Vec3(0, 0, 1))){
            units.add(new ScmAdaptiveStateModel.Actuator(axis.scale(4), Vec3.ZERO, 0.5D));
        }
        var model = ScmAdaptiveStateModel.sample(units, DT, 0.2D, 0.05D);
        Vec3 desired = new Vec3(0.2D, 0.4D, -0.3D), current = new Vec3(0.05D, -0.1D, 0.1D);
        Vec3 axis = desired.subtract(current).normalize();
        Vec3 expected = axis.scale(model.velocityFeedback(axis, false, desired.dot(axis), current.dot(axis), 0.2D));
        require(expected.lengthSqr() > 0, "Diagonal fixture has no authority");
        require(expected.distanceToSqr(model.linearVelocityFeedback(desired, current, 0.2D)) < 1.0E-18D,
                "A feasible diagonal request changed behavior");
    }

    private static void descent(){
        var model = liftModel();
        Vec3 result = model.linearVelocityFeedback(new Vec3(0, -0.5D, 0), new Vec3(0.3D, 0, 0), 0.2D);
        require(result.y < 0 && result.y >= -GRAVITY - 1.0E-9D,
                "Descent lost the ability to reduce supporting thrust: " + result);
    }

    private static void unavailableAxis(){
        var model = liftModel();
        require(model.linearVelocityFeedback(new Vec3(1, 0, 0), Vec3.ZERO, 0.2D).lengthSqr() == 0,
                "An unavailable axis produced thrust");
        require(model.linearVelocityFeedback(Vec3.ZERO, Vec3.ZERO, 0.2D).lengthSqr() == 0,
                "Zero error produced a correction");
    }

    private static void precisionLift(){
        double mass = 20_000D, weight = mass * GRAVITY;
        var units = List.of(
                new ScmPrecisionAllocator.Unit(new Vec3(0, weight * 0.99D, 0), Vec3.ZERO, true),
                new ScmPrecisionAllocator.Unit(new Vec3(0, weight * 2, 0), Vec3.ZERO, false));
        double request = weight + mass * 0.02D;
        var allocation = ScmPrecisionAllocator.allocate(units, new Vec3(0, request, 0), Vec3.ZERO, null);
        double[] controls = allocation.controls();
        double achieved = units.get(0).force().y * controls[0] + units.get(1).force().y * controls[1];
        require(!allocation.precisionOnly(), "Precision providers lack enough lift but were accepted alone");
        require(achieved > weight, "Allocation erased requested climb: weight=" + weight + ", actual=" + achieved);
    }

    private static void run(String name, Runnable check){
        try{
            check.run();
            System.out.println("PASS: " + name);
        }catch(AssertionError err){
            failures.add(name + ": " + err.getMessage());
            System.out.println("FAIL: " + failures.getLast());
        }
    }

    private static void require(boolean condition, String message){
        if(!condition) throw new AssertionError(message);
    }
}
