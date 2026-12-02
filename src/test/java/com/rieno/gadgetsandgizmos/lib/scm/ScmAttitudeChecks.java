package com.rieno.gadgetsandgizmos.lib.scm;

import com.rieno.gadgetsandgizmos.lib.physics.SableAssemblyDynamicsApi.Tensor;
import net.minecraft.SharedConstants;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Exercise retained tilt, continuous angle branches, feedback poles and physical thrust allocation
public final class ScmAttitudeChecks{
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 NORTH = new Vec3(0, 0, -1);
    private static final ScmOrientation FRAME = ScmOrientation.fromMount(null, null);
    private static int checks;

    public static void main(String[] args){
        net.neoforged.fml.loading.LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        check(ScmAngleControl.Axis.PITCH.clamp(180) == 180, "Pitch requests can pass the vertical pole and reach inversion");
        for(var axis : List.of(ScmAngleControl.Axis.PITCH, ScmAngleControl.Axis.ROLL)){
            for(double angle : new double[]{-181, -180, -179, 179, 180, 181}){
                var hold = ScmAngleControl.capture(axis, angle, ScmAngleControl.Reference.NORTH_RELATIVE, new Quaterniond(), FRAME);
                for(int step = 0; step <= 200; step++){
                    double value = angle * step / 200;
                    Quaterniond rotation = axis == ScmAngleControl.Axis.PITCH ? new Quaterniond().rotateX(Math.toRadians(value))
                            : new Quaterniond().rotateZ(-Math.toRadians(value));
                    var feedback = hold.sample(rotation, FRAME, Vec3.ZERO);
                    check(Math.abs(feedback.errorRadians() - ScmRotaryAngles.wrap(Math.toRadians(angle - value))) < 1.0E-6,
                            "Angle feedback stays continuous across either inverted branch");
                }
                Quaterniond pose = axis == ScmAngleControl.Axis.PITCH ? new Quaterniond().rotateX(Math.toRadians(angle))
                        : new Quaterniond().rotateZ(-Math.toRadians(angle));
                var target = ScmAttitudeControl.resolve(null, List.of(hold));
                check(ScmAttitudeControl.sample(target, pose, FRAME, Vec3.ZERO).reached(0.001, 0.001), "Implicit hover leveling uses the requested inclination");
                Quaterniond disturbed = axis == ScmAngleControl.Axis.ROLL ? new Quaterniond().rotateX(0.005).mul(pose)
                        : new Quaterniond().rotateZ(0.005).mul(pose);
                var recovery = ScmAttitudeControl.sample(target, disturbed, FRAME, Vec3.ZERO);
                check(recovery.errorRadians().length() < 0.01, "A small disturbance near inversion does not request a half-turn upright");
                var restored = ScmAngleControl.Hold.fromTag(hold.toTag()).orElseThrow();
                check(restored.sample(pose, FRAME, Vec3.ZERO).reached(0.001, 0.001), "Saved angle baselines and branches retain inversion");
            }
        }
        for(Direction forward : Direction.values()) for(Direction up : Direction.values()){
            if(!ScmOrientation.isValid(forward, up)) continue;
            var frame = new ScmOrientation(forward, up);
            Quaterniond craft = new Quaterniond().rotateY(0.7).rotateX(2.3).rotateZ(-2.8);
            Quaterniond body = new Quaterniond(craft).mul(frame.rotation().conjugate());
            var captured = ScmAttitudeControl.capture(body, frame);
            Quaterniond yawed = new Quaterniond().rotateY(1.1).mul(body);
            check(ScmAttitudeControl.sample(captured, yawed, frame, UP.scale(0.8)).reached(0.001, 0.001),
                    "Captured pitch and roll tolerate navigation yaw for every mounting frame");
            var relative = ScmAngleControl.capture(ScmAngleControl.Axis.ROLL, 180, ScmAngleControl.Reference.CURRENT_VECTOR, body, frame);
            var desired = ScmAttitudeControl.resolve(null, List.of(relative));
            Quaterniond end = new Quaterniond(craft).rotateZ(-Math.PI).mul(frame.rotation().conjugate());
            check(ScmAttitudeControl.sample(desired, end, frame, Vec3.ZERO).reached(0.001, 0.001), "Current Vector targets preserve their captured noncanonical baseline");
        }
        var pitch = ScmAngleControl.capture(ScmAngleControl.Axis.PITCH, 120, ScmAngleControl.Reference.NORTH_RELATIVE, new Quaterniond(), FRAME);
        var roll = ScmAngleControl.capture(ScmAngleControl.Axis.ROLL, 150, ScmAngleControl.Reference.NORTH_RELATIVE, new Quaterniond(), FRAME);
        for(int step = 0; step <= 200; step++){
            Quaterniond pose = new Quaterniond().rotateX(Math.toRadians(120.0 * step / 200)).rotateZ(-Math.toRadians(150.0 * step / 200));
            pitch.sample(pose, FRAME, Vec3.ZERO); roll.sample(pose, FRAME, Vec3.ZERO);
        }
        var combined = ScmAttitudeControl.resolve(null, List.of(pitch, roll));
        check(ScmAttitudeControl.sample(combined, new Quaterniond().rotateX(Math.toRadians(120)).rotateZ(-Math.toRadians(150)), FRAME, Vec3.ZERO)
                .reached(0.001, 0.001), "Independent pitch and roll targets share one inclination reference");

        ScmAdaptiveStateModel model = model();
        for(double angle : new double[]{-181, -180, -179, 90, 179, 180, 181}){
            for(boolean pitching : new boolean[]{false, true}){
                Quaterniond targetPose = pitching ? new Quaterniond().rotateX(Math.toRadians(angle)) : new Quaterniond().rotateZ(-Math.toRadians(angle));
                var target = ScmAttitudeControl.capture(targetPose, FRAME);
                Quaterniond pose = new Quaterniond(); Vec3 rate = UP.scale(0.25);
                for(int tick = 0; tick < 500; tick++){
                    var feedback = ScmAttitudeControl.sample(target, pose, FRAME, rate);
                    Vec3 correction = feedback.acceleration(model, 0.6);
                    check(Math.abs(correction.y) < 1.0E-8, "Inclination feedback does not consume navigation yaw");
                    rate = rate.add(correction.scale(0.05));
                    if(rate.lengthSqr() > 1.0E-16) pose = new Quaterniond().rotationAxis(rate.length() * 0.05,
                            rate.x / rate.length(), rate.y / rate.length(), rate.z / rate.length()).mul(pose).normalize();
                }
                var settled = ScmAttitudeControl.sample(target, pose, FRAME, rate);
                check(settled.reached(0.05, 0.001), "Closed-loop motion reaches and retains a commanded inversion while yawing");
                check(Math.abs(rate.y - 0.25) < 1.0E-10, "Yaw rate remains independent of the pitch/roll hold");
                check(settled.acceleration(model, 0).lengthSqr() == 0, "Zero strength releases inclination correction");
            }
        }
        for(var axis : List.of(ScmAngleControl.Axis.PITCH, ScmAngleControl.Axis.ROLL)){
            for(double angle : new double[]{-180, -179.9, 179.9, 180}){
                var hold = ScmAngleControl.capture(axis, angle, ScmAngleControl.Reference.NORTH_RELATIVE, new Quaterniond(), FRAME);
                Quaterniond pose = new Quaterniond(); Vec3 rate = Vec3.ZERO;
                String action = axis == ScmAngleControl.Axis.PITCH ? "ship_pitch" : "ship_roll";
                var target = ScmAttitudeControl.resolve(null, List.of(hold));
                Vec3 initialHover = ScmAttitudeControl.sample(target, pose, FRAME, rate).acceleration(model, 1);
                check(ScmControlPriority.remainingTorque(initialHover, Set.of(action), NORTH, UP).length() < 1.0E-6,
                        "Hover does not choose an unclaimed half-turn axis when starting an inverted angle request");
                for(int tick = 0; tick < 600; tick++){
                    target = ScmAttitudeControl.resolve(null, List.of(hold));
                    var feedback = hold.sample(pose, FRAME, rate);
                    Vec3 alpha = feedback.acceleration(model);
                    Vec3 hover = ScmAttitudeControl.sample(target, pose, FRAME, rate).acceleration(model, 1);
                    alpha = alpha.add(ScmControlPriority.remainingTorque(hover, Set.of(action), transform(pose, NORTH), transform(pose, UP)));
                    rate = rate.add(alpha.scale(0.05));
                    if(rate.lengthSqr() > 1.0E-16) pose = new Quaterniond().rotationAxis(rate.length() * 0.05,
                            rate.x / rate.length(), rate.y / rate.length(), rate.z / rate.length()).mul(pose).normalize();
                    if(tick == 400){
                        pose = (axis == ScmAngleControl.Axis.ROLL ? new Quaterniond().rotateX(0.005) : new Quaterniond().rotateZ(0.005)).mul(pose);
                    }
                }
                check(hold.sample(pose, FRAME, rate).reached(0.05, 0.001), "Angle nodes retain their requested inversion after reaching the target with hover active");
                check(transform(pose, UP).y < -0.99, "Residual hover recovery never flips the held inverted craft upright");
            }
        }
        var response = model.feedback(new Vec3(1, 0, 0), true, 0.2, 0, 0.4);
        check(response.firstPole() < 0 && response.secondPole() < 0 && response.acceleration() <= response.positiveAuthority(), "Hold poles remain stable and respect available torque");
        model.setActuatorLag(0.8);
        var delayed = model.feedback(new Vec3(1, 0, 0), true, 0.2, 0, 0.4);
        check(Math.abs(delayed.firstPole()) < Math.abs(response.firstPole()), "Slow steering actuators select slower hold poles");

        var mode = ScmControlModeRegistry.resolve(ScmBuiltinControlModes.AIRSHIP_ID.toString());
        Quaterniond inverted = new Quaterniond().rotateZ(Math.PI);
        var output = mode.navigate(new ScmControlMode.ControlInput(Vec3.ZERO, Vec3.ZERO, Vec3.ZERO,
                transform(inverted, NORTH), transform(inverted, UP), transform(inverted, new Vec3(1, 0, 0)),
                new Vec3(5, 2, -8), new Vec3(5, 2, -8), Vec3.ZERO,
                3, 0.1, 1, false, 100, 100, 3, -1, true, true, false, 0, 0, model));
        check(output.force().lengthSqr() > 0 && output.torque().x == 0 && output.torque().z == 0,
                "Airship navigation retains translation and world-yaw steering at an inverted attitude");
        check(ScmControlPriority.remainingAttitudeTorque(new Vec3(2, 3, 4), UP).equals(new Vec3(0, 3, 0)), "Automatic steering keeps world yaw when tilt is held");
        check(!ScmCommandRouting.isActiveManualControl("ship_hold_attitude", 0, 1), "Holding inclination does not disable collision avoidance");
        check(ScmCommandRouting.allowsCollisionAvoidance("ship_follow", true, false), "Follow collision guidance remains available with retained inclination");
        for(String action : List.of("ship_hover", "ship_navigate", "ship_follow", "ship_yaw")){
            check(!ScmCommandRouting.supersededByMotionHold(action, false, "ship_hold_attitude", false), "Automatic movement and yaw do not cancel inclination hold");
        }
        check(!ScmCommandRouting.supersededByMotionHold("ship_roll", true, "ship_hold_attitude", false), "Roll angle targets can update a retained inclination");
        check(ScmCommandRouting.supersededByMotionHold("ship_roll", false, "ship_hold_attitude", false), "Direct roll releases the retained inclination");
        check(ScmCommandRouting.usesRecoveryStrength("ship_hold_attitude") && ScmCommandRouting.isActiveRotation("ship_hold_attitude", 0, 0.2, false), "The strength node retains physical torque authority");
        check(ScmCommandRouting.activeActions("ship_hold_attitude", true, Set.of("ship_hold_attitude")).contains("ship_hold_attitude"), "Completion does not release the held pose");

        for(double bank : new double[]{0, 45, 90, 135, 179.9, 180, 180.1}){
            Quaterniond pose = new Quaterniond().rotateZ(Math.toRadians(bank));
            Vec3 forward = transform(pose, NORTH), up = transform(pose, UP);
            Vec3 support = ScmControlAxes.withGravitySupport(Vec3.ZERO, UP.scale(9.81));
            check(support.equals(UP.scale(9.81)), "Support follows gravity across all bank angles");
            Set<String> actions = ScmControlAxes.withSupportActions(Set.of(), support, forward, up);
            if(Math.abs(up.dot(UP)) > 1.0E-5) check(actions.contains(up.y > 0 ? "ship_ascend" : "ship_descend"), "Support selects the correct signed vertical group");
            if(Math.abs(forward.cross(up).dot(UP)) > 1.0E-5) check(actions.contains(forward.cross(up).y > 0 ? "ship_strafe_right" : "ship_strafe_left"), "Sideways support selects the current lateral group");
            List<ScmPrecisionAllocator.Unit> units = units(pose);
            Vec3 force = new Vec3(2, 9.81, 1);
            var allocation = ScmPrecisionAllocator.allocate(units, force, Vec3.ZERO, null);
            Vec3 achieved = Vec3.ZERO;
            for(int idx = 0; idx < units.size(); idx++) achieved = achieved.add(units.get(idx).force().scale(allocation.controls()[idx]));
            check(achieved.distanceTo(force) < 0.01, "Physical thrust allocation supports gravity and navigation while banked");
        }
        check(ScmControlAxes.withLiftSupport(Vec3.ZERO, new Vec3(0, -1, 0), UP).equals(new Vec3(0, -1, 0)), "The existing lift API supports negative controller-space gravity");
        check(ScmControlAxes.withGravitySupport(UP.scale(-0.2), UP).equals(UP.scale(-0.2)), "Authored descent remains independent of support routing");
        articulated();
        System.out.println("SCM attitude checks passed: " + checks);
    }

    private static void articulated(){
        Tensor inertia = Tensor.of(new Matrix3d());
        Vec3 down = UP.scale(-1);
        var primary = new ScmArticulatedFlightControl.Carriage(UUID.randomUUID(), true, 1, inertia, Vec3.ZERO, Vec3.ZERO, Vec3.ZERO, down, units(new Quaterniond()));
        Vec3 tilted = new Vec3(0.1, -1, 0).normalize();
        var follower = new ScmArticulatedFlightControl.Carriage(UUID.randomUUID(), false, 1, inertia, new Vec3(0, 0, 2), Vec3.ZERO, Vec3.ZERO, tilted, units(new Quaterniond()));
        var requests = ScmArticulatedFlightControl.requests(List.of(primary, follower), List.of(), UP.scale(19.62), Vec3.ZERO,
                UP.scale(19.62), 0.05, 0.01, 0.01, down);
        Vec3 error = ScmControlAxes.uprightError(tilted, down, NORTH);
        check(requests.get(1).torque().dot(error) > 0, "Follower carriages recover toward the retained inverted pole");
        check(requests.get(0).force().add(requests.get(1).force()).distanceTo(UP.scale(19.62)) < 1.0E-8, "Follower attitude does not rotate gravity compensation");
    }

    private static ScmAdaptiveStateModel model(){
        List<ScmAdaptiveStateModel.Actuator> actuators = new ArrayList<>();
        for(Vec3 axis : List.of(new Vec3(1, 0, 0), UP, new Vec3(0, 0, 1))){
            actuators.add(new ScmAdaptiveStateModel.Actuator(axis.scale(12), Vec3.ZERO, 0));
            actuators.add(new ScmAdaptiveStateModel.Actuator(axis.scale(-12), Vec3.ZERO, 0));
            actuators.add(new ScmAdaptiveStateModel.Actuator(Vec3.ZERO, axis.scale(12), 0));
            actuators.add(new ScmAdaptiveStateModel.Actuator(Vec3.ZERO, axis.scale(-12), 0));
        }
        var model = ScmAdaptiveStateModel.sample(actuators, 0.05, 0.01, 0.001);
        model.setActuatorLag(0.15);
        return model;
    }

    private static List<ScmPrecisionAllocator.Unit> units(Quaterniondc rotation){
        List<ScmPrecisionAllocator.Unit> units = new ArrayList<>();
        for(Vec3 axis : List.of(new Vec3(1, 0, 0), UP, new Vec3(0, 0, 1))){
            Vec3 direction = transform(rotation, axis).scale(20);
            units.add(new ScmPrecisionAllocator.Unit(direction, Vec3.ZERO, false));
            units.add(new ScmPrecisionAllocator.Unit(direction.scale(-1), Vec3.ZERO, false));
            units.add(new ScmPrecisionAllocator.Unit(Vec3.ZERO, direction, false));
            units.add(new ScmPrecisionAllocator.Unit(Vec3.ZERO, direction.scale(-1), false));
        }
        return List.copyOf(units);
    }
    private static Vec3 transform(Quaterniondc rotation, Vec3 val){
        Vector3d res = rotation.transform(new Vector3d(val.x, val.y, val.z)); return new Vec3(res.x, res.y, res.z);
    }
    private static void check(boolean condition, String message){ if(!condition) throw new AssertionError(message); checks++; }
}
