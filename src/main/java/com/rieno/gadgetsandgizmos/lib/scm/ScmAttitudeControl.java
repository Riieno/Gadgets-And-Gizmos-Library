package com.rieno.gadgetsandgizmos.lib.scm;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

import java.util.List;

// Hold a craft's inclination relative to gravity while leaving world yaw available
public final class ScmAttitudeControl{
    private static final Vec3 WORLD_UP = new Vec3(0, 1, 0);
    private ScmAttitudeControl(){}

    // Store the authored craft axes, independent of its block mounting face
    public record Target(Vec3 forward, Vec3 up){
        public Target{
            forward = finite(forward).normalize();
            if(forward.lengthSqr() < 1.0E-12D) forward = new Vec3(0, 0, -1);
            up = finite(up).subtract(forward.scale(finite(up).dot(forward))).normalize();
            if(up.lengthSqr() < 1.0E-12D){
                Vec3 reference = Math.abs(forward.y) < 0.9D ? WORLD_UP : new Vec3(0, 0, 1);
                up = reference.subtract(forward.scale(reference.dot(forward))).normalize();
            }
        }

        // Return an owned quaternion for composing individual angle targets
        public Quaterniond rotation(){
            Vec3 right = forward.cross(up);
            Vec3 back = forward.scale(-1);
            return new Matrix3d(right.x, right.y, right.z, up.x, up.y, up.z,
                    back.x, back.y, back.z).getNormalizedRotation(new Quaterniond());
        }

        // The gravity pole is unchanged by any world-yaw rotation of the target
        public Vec3 pole(){ return transform(rotation().conjugate(), WORLD_UP); }
    }

    public static Target capture(Quaterniondc bodyRotation, ScmOrientation frame){
        return fromRotation(new Quaterniond(bodyRotation).mul(frame.rotation()).normalize());
    }

    // Start with a retained pose, then apply pitch and roll requests in their authored frames
    public static Target resolve(Target captured, List<ScmAngleControl.Hold> angles){
        Quaterniond rotation = captured == null ? null : captured.rotation();
        if(rotation == null){
            for(var angle : angles){
                if(angle.axis() != ScmAngleControl.Axis.YAW){ rotation = angle.baselineRotation(); break; }
            }
        }
        if(rotation == null) return null;
        for(var axis : List.of(ScmAngleControl.Axis.PITCH, ScmAngleControl.Axis.ROLL)){
            for(var angle : angles) if(angle.axis() == axis) rotation = angle.targetRotation(rotation);
        }
        return fromRotation(rotation);
    }

    // Compare the retained local gravity pole instead of Euler angles or the unmodified hull up
    public static Feedback sample(Target target, Quaterniondc bodyRotation, ScmOrientation frame, Vec3 angularVelocity){
        Quaterniond rotation = new Quaterniond(bodyRotation).mul(frame.rotation()).normalize();
        Quaterniond desired = target.rotation();
        Vec3 pole = transform(rotation, transform(new Quaterniond(desired).conjugate(), WORLD_UP));
        Quaterniond difference = new Quaterniond(desired).mul(new Quaterniond(rotation).conjugate());
        Vec3 preferred = new Vec3(difference.x, difference.y, difference.z).scale(difference.w < 0 ? -1 : 1);
        Vec3 error = ScmControlAxes.uprightError(pole, WORLD_UP, preferred);
        Vec3 rate = finite(angularVelocity);
        rate = rate.subtract(WORLD_UP.scale(rate.dot(WORLD_UP)));
        return new Feedback(error, rate);
    }

    // Keep the existing live authority and actuator-lag pole selection around the retained inclination
    public record Feedback(Vec3 errorRadians, Vec3 rateRadians){
        public Vec3 acceleration(ScmAdaptiveStateModel model, double strength){
            return model == null ? Vec3.ZERO : model.angularFeedback(errorRadians, rateRadians, strength);
        }
        public Vec3 acceleration(ScmAdaptiveStateModel model, double strength, ScmPidController controller){
            return model == null ? Vec3.ZERO : model.angularFeedback(errorRadians, rateRadians, strength, controller);
        }
        public boolean reached(double toleranceDegrees, double rateTolerance){
            return errorRadians.length() <= Math.toRadians(Math.max(0, toleranceDegrees))
                    && rateRadians.length() <= Math.max(0, rateTolerance);
        }
    }

    private static Target fromRotation(Quaterniondc rotation){
        return new Target(transform(rotation, new Vec3(0, 0, -1)), transform(rotation, WORLD_UP));
    }
    private static Vec3 transform(Quaterniondc rotation, Vec3 val){
        Vector3d res = rotation.transform(new Vector3d(val.x, val.y, val.z));
        return new Vec3(res.x, res.y, res.z);
    }
    private static Vec3 finite(Vec3 val){
        return val != null && Double.isFinite(val.x) && Double.isFinite(val.y) && Double.isFinite(val.z) ? val : Vec3.ZERO;
    }
}
