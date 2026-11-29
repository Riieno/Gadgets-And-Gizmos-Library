package com.rieno.gadgetsandgizmos.lib.scm;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.world.level.block.entity.BlockEntity;

// Define the built-in airship, ground/sea and plane SCM control modes
public final class ScmBuiltinControlModes {
    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           Constants
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    public static final String NAMESPACE = "createthrusters";
    public static final ResourceLocation AIRSHIP_ID = id("airship");
    public static final ResourceLocation GROUND_SEA_ID = id("car");
    public static final ResourceLocation PLANE_ID = id("plane");
    public static final ResourceLocation IK_ID = id("ik");
    /** Retain the original serialized API name for saved profiles and integrations. */
    public static final ResourceLocation CAR_ID = GROUND_SEA_ID;
    private static final Set<ResourceLocation> BUILTINS = Set.of(
            AIRSHIP_ID, GROUND_SEA_ID, PLANE_ID, IK_ID);
    private static final double MIN_CLEARANCE = 3.0D;
    private static boolean groundSeaEnabled = true;
    private static boolean planeEnabled = true;
    private static boolean ikEnabled;

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        PRELOAD / SETUP
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Initialize the SCM builtin control modes
    private ScmBuiltinControlModes() {
    }

    // Register the defaults
    static void registerDefaults() {
        ScmControlModeRegistry.register(new AirshipMode());
        if(groundSeaEnabled) ScmControlModeRegistry.register(new GroundSeaMode());
        if(planeEnabled) ScmControlModeRegistry.register(new PlaneMode());
        if (ikEnabled) ScmControlModeRegistry.register(new LeggedMode());
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           Functions
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Check if this is builtin
    public static boolean isBuiltin(ResourceLocation id) {
        return BUILTINS.contains(id);
    }

    // Enable or remove ground/sea control without changing its saved identifier
    public static synchronized void setGroundSeaEnabled(boolean enabled){
        groundSeaEnabled = enabled;
        ScmControlModeRegistry.setBuiltin(GROUND_SEA_ID, enabled ? new GroundSeaMode() : null);
    }

    // Check whether ground/sea control is available
    public static synchronized boolean isGroundSeaEnabled(){
        return groundSeaEnabled;
    }

    // Enable or remove plane control without changing its saved identifier
    public static synchronized void setPlaneEnabled(boolean enabled){
        planeEnabled = enabled;
        ScmControlModeRegistry.setBuiltin(PLANE_ID, enabled ? new PlaneMode() : null);
    }

    // Check whether plane control is available
    public static synchronized boolean isPlaneEnabled(){
        return planeEnabled;
    }

    // Enable or remove the experimental IK control mode from the shared selector
    public static synchronized void setIkEnabled(boolean enabled) {
        ikEnabled = enabled;
        ScmControlModeRegistry.setBuiltin(IK_ID, enabled ? new LeggedMode() : null);
    }

    // Check whether the experimental IK control mode is available
    public static synchronized boolean isIkEnabled() {
        return ikEnabled;
    }

    // Reuse ground navigation for optional vehicles whose native controller owns the running gear
    public static ScmControlMode nativeGroundMode(ResourceLocation id, String name, Predicate<BlockEntity> available){
        java.util.Objects.requireNonNull(id);
        java.util.Objects.requireNonNull(name);
        java.util.Objects.requireNonNull(available);
        return new GroundSeaMode(){
            // Retain the consuming mod's vehicle identifier
            @Override public ResourceLocation id(){ return id; }
            // Show the consuming mod's vehicle label
            @Override public String displayName(){ return name; }
            // Require the native controller on this host's craft
            @Override public boolean isAvailable(BlockEntity host){ return available.test(host); }
        };
    }

    // Get the id
    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NAMESPACE, path);
    }

    // Handle the airship mode
    private static final class AirshipMode implements ScmControlMode {
        // Get the id
        @Override
        public ResourceLocation id() {
            return AIRSHIP_ID;
        }

        // Get the airship mode display name
        @Override
        public String displayName() {
            return "Airship";
        }

        // Navigate the airship mode
        @Override
        public ControlOutput navigate(ControlInput input) {
            return navigate(input, null);
        }

        @Override
        public ControlOutput navigate(ControlInput input, Vec3 headingDirection){
            Vec3 heading = headingDirection == null ? input.pathDirection() : headingDirection;
            Vec3 error = input.target().subtract(input.position());
            double targetDistance = error.length();
            boolean terminalCapture = !input.transitWaypoint()
                    && targetDistance <= Math.max(2.0D, input.tolerance() * 2.0D);
            double desiredSpeed = input.transitWaypoint() || input.hasPropulsionRequest()
                    ? Math.min(input.targetSpeed(), input.travelSpeedLimit())
                    : Math.min(input.travelSpeedLimit(), Math.min(input.targetSpeed(),
                    targetDistance * Math.max(0.75D, input.distanceResponse())));
            if(headingDirection != null && input.transitWaypoint()){
                desiredSpeed = com.rieno.gadgetsandgizmos.lib.navigation.SplineRouteTraversal.headingSpeedLimit(input.forward(), heading, desiredSpeed);
            }
            Vec3 captureDirection = terminalCapture ? error.normalize() : input.pathDirection();
            Vec3 desiredVelocity = captureDirection.scale(desiredSpeed);
            ScmAdaptiveStateModel model = input.stateModel();
            boolean liveModel = model != null && model.available();
            boolean liveLinear = liveModel && (model.authority(
                    input.pathDirection(), false, true) > 0.0D
                    || model.authority(input.pathDirection(), false, false) > 0.0D);
            boolean separatePropulsion = input.hasPropulsionRequest() && !terminalCapture;
            Vec3 force = separatePropulsion ? Vec3.ZERO : (liveLinear
                    ? model.linearVelocityFeedback(desiredVelocity, input.velocity(),
                    input.tolerance()) : new Vec3(
                    ScmStateFeedback.velocityAcceleration(
                            desiredVelocity.x, input.velocity().x, 0.45D),
                    ScmStateFeedback.velocityAcceleration(
                            desiredVelocity.y, input.velocity().y, 0.45D),
                    ScmStateFeedback.velocityAcceleration(
                            desiredVelocity.z, input.velocity().z, 0.45D)))
                    .add(input.accumulatedError().scale(0.08D));
            double driveStrength = input.hasPropulsionRequest()
                    ? speedControlLevel(input, desiredSpeed)
                    : Mth.clamp(force.length(), 0.0D, 1.0D);
            if(separatePropulsion){
                double pathSpeed = input.velocity().dot(input.pathDirection());
                double propulsion = liveLinear
                        ? model.velocityFeedback(input.pathDirection(), false,
                        desiredSpeed, pathSpeed, input.tolerance())
                        : Mth.clamp(ScmStateFeedback.velocityAcceleration(
                        desiredSpeed, pathSpeed, 0.45D), -3.5D, 3.5D);
                if(propulsion > 0.0D) propulsion *= input.propulsion();
                Vec3 lateralVelocity = input.velocity().subtract(
                        input.pathDirection().scale(pathSpeed));
                Vec3 lateralCorrection = liveLinear
                        ? model.linearVelocityFeedback(Vec3.ZERO, lateralVelocity,
                        input.tolerance()) : lateralVelocity.scale(-2.2D);
                if(liveLinear) lateralCorrection = lateralCorrection.subtract(
                        input.pathDirection().scale(
                                lateralCorrection.dot(input.pathDirection())));
                force = input.pathDirection().scale(propulsion)
                        .add(lateralCorrection)
                        .add(input.accumulatedError().scale(0.08D));
            }
            boolean faceTravel = input.preferForward() && (input.transitWaypoint()
                    || error.length() > Math.max(2, input.tolerance() * 2));
            if (faceTravel) {
                Vec3 forward = horizontal(input.forward());
                Vec3 path = horizontal(heading);
                double alignment = Mth.clamp(forward.dot(path), -1.0D, 1.0D);
                double engagement = Mth.clamp((alignment + 0.15D) / 0.75D, 0.0D, 1.0D);
                double forwardDemand = force.dot(forward);
                if (engagement <= 1.0E-6D) {
                    forwardDemand = Math.min(0.0D,
                            -input.velocity().dot(forward) * 0.8D);
                } else {
                    forwardDemand *= engagement;
                }
                force = new Vec3(0.0D, force.y, 0.0D).add(forward.scale(
                        liveLinear ? forwardDemand
                                : Mth.clamp(forwardDemand, -3.5D, 3.5D)));
            }
            Vec3 worldUp = new Vec3(0.0D, 1.0D, 0.0D);
            Vec3 horizontalPath = new Vec3(heading.x, 0.0D, heading.z);
            double yawError = ScmHeadingControl.yawError(input.forward(), horizontalPath, input.angularVelocity().y);
            boolean liveYaw = liveModel && (model.authority(worldUp, true, true) > 0.0D
                    || model.authority(worldUp, true, false) > 0.0D);
            Vec3 torque = worldUp.scale(Mth.clamp(liveYaw
                    ? model.feedback(worldUp, true, yawError,
                    input.angularVelocity().dot(worldUp)).acceleration() :
                    ScmStateFeedback.acceleration(yawError,
                            input.angularVelocity().dot(worldUp),
                            ScmStateFeedback.lqrForResponse(0.9D)),
                    -3.5D, 3.5D));
            return new ControlOutput(
                    force, torque, true, 0.75D, 0.0D, driveStrength);
        }
    }

    // Handle the ground/sea mode
    private static class GroundSeaMode implements ScmControlMode {
        // Keep native ground pilots on terrain-aware navigation
        @Override public boolean usesGroundNavigation(){ return true; }
        // Get the id
        @Override
        public ResourceLocation id() {
            return GROUND_SEA_ID;
        }

        // Get the ground/sea mode display name
        @Override
        public String displayName() {
            return "Ground/Sea";
        }

        // Navigate the ground/sea mode
        @Override
        public ControlOutput navigate(ControlInput input) {
            Vec3 worldUp = new Vec3(0.0D, 1.0D, 0.0D);
            Vec3 forward = horizontal(input.forward());
            Vec3 path = horizontal(input.pathDirection());
            if (forward.lengthSqr() <= 1.0E-12D || path.lengthSqr() <= 1.0E-12D) {
                return new ControlOutput(Vec3.ZERO, Vec3.ZERO, false, 0.0D, 0.0D);
            }
            double alignment = Mth.clamp(forward.dot(path), -1.0D, 1.0D);
            // Reverse only for an explicit blocked-vehicle recovery. A target
            // behind the car remains a forward turn instead of changing gear.
            boolean reverseRequested = input.reverseRecovery();
            double dir = reverseRequested ? -1.0D : 1.0D;
            Vec3 offset = input.target().subtract(input.position());
            double distance = Math.sqrt(offset.x * offset.x + offset.z * offset.z);
            // Route waypoints are steering references, not stopping points.
            // Reserve terminal braking for the actual command target so cars
            // retain speed through consecutive, clear route legs.
            double desiredSpeed = input.transitWaypoint()
                    ? Math.min(input.targetSpeed(), input.travelSpeedLimit())
                    : safeTargetSpeed(input, distance);
            double headingAlignment = Math.max(0.0D, dir * alignment);
            double headingSpeedFloor = input.transitWaypoint() ? 0.60D : 0.12D;
            desiredSpeed *= headingSpeedFloor
                    + (1.0D - headingSpeedFloor) * headingAlignment;
            double currentSpeed = input.velocity().dot(forward);
            double throttle;
            double driveStrength;
            if (input.hasPropulsionRequest()) {
                double requested = propulsionDemand(input, dir * currentSpeed, desiredSpeed);
                // Steering selects direction and physical correction. The
                // scalar speed channel holds the permitted speed independently
                // of heading and never becomes reverse propulsion.
                driveStrength = speedControlLevel(input, desiredSpeed);
                throttle = dir * requested
                        * (0.12D + 0.88D * headingAlignment);
            } else {
                throttle = Mth.clamp(
                        (dir * desiredSpeed - currentSpeed) * 0.18D, -1.0D, 1.0D);
                driveStrength = Math.abs(throttle);
            }

            Vec3 facingPath = dir < 0.0D ? path.scale(-1.0D) : path;
            double yawError = signedAngle(forward, facingPath, worldUp);
            double yawRate = input.angularVelocity().dot(worldUp);
            // Retain the heading request while damping the measured turn rate.
            // This is a steering PD term, not a binary left/right selector.
            double steering = ScmControlAxes.routeSteeringDemand(
                    yawError, input.pathCurvature(), currentSpeed,
                    yawRate, input.steeringFeedForward());
            if (Math.abs(throttle) < 0.04D && Math.abs(yawError) > 0.2D
                    && Math.abs(currentSpeed) < 0.25D && desiredSpeed > 1.0E-4D
                    && (!input.hasPropulsionRequest() || input.propulsion() > 1.0E-5D)) {
                throttle = dir * 0.12D;
            }
            return new ControlOutput(
                    forward.scale(throttle), worldUp.scale(steering),
                    false, 0.0D, dir, driveStrength);
        }
    }

    // Handle the plane mode
    private static final class PlaneMode implements ScmControlMode {
        private static final double GRAVITY = 9.81D;
        private static final double MAX_BANK_RADIANS = Math.toRadians(38.0D);
        // Share of the requested speed a plane needs before it may climb or bank
        private static final double ROTATE_SPEED_FRACTION = 0.4D;
        // Lowest rotation speed used for slow requested speeds
        private static final double MIN_ROTATE_SPEED = 6.0D;
        // Share of the requested speed kept as airspeed until the final approach
        private static final double MIN_AIRSPEED_FRACTION = 0.6D;

        // Get the id
        @Override
        public ResourceLocation id() {
            return PLANE_ID;
        }

        // Get the plane mode display name
        @Override
        public String displayName() {
            return "Plane";
        }

        // Navigate the plane mode
        @Override
        public ControlOutput navigate(ControlInput input) {
            Vec3 worldUp = new Vec3(0.0D, 1.0D, 0.0D);
            double speed = Math.max(0.1D, input.velocity().length());
            double turnRadius = speed * speed / (GRAVITY * Math.tan(MAX_BANK_RADIANS));
            double predictionSeconds = Mth.clamp(1.0D + turnRadius / Math.max(8.0D, speed * 8.0D),
                    1.0D, 6.0D);
            Vec3 predictedPosition = input.position().add(input.velocity().scale(predictionSeconds));
            Vec3 predictedError = input.target().subtract(predictedPosition);
            Vec3 horizontalPath = horizontal(input.pathDirection());
            if (horizontalPath.lengthSqr() <= 1.0E-12D) {
                horizontalPath = horizontal(predictedError);
            }
            double horizontalDistance = Math.max(1.0D, horizontal(predictedError).length());
            double arcLength = Math.max(horizontalDistance, turnRadius * 0.75D);
            double climbSlope = Mth.clamp(predictedError.y / arcLength, -0.45D, 0.45D);
            // Below rotation speed the plane rolls out level on full power instead of pulling up into a stall
            double rotateSpeed = Math.max(MIN_ROTATE_SPEED, input.targetSpeed() * ROTATE_SPEED_FRACTION);
            boolean belowRotation = input.velocity().length() < rotateSpeed;
            if(belowRotation) climbSlope = 0.0D;
            Vec3 desiredForward = normalize(
                    horizontalPath.add(worldUp.scale(climbSlope)), input.forward());

            Vec3 horizontalForward = horizontal(input.forward());
            double yawError = signedAngle(horizontalForward, horizontal(desiredForward), worldUp);
            double pitchError = Math.asin(Mth.clamp(desiredForward.y, -1.0D, 1.0D))
                    - Math.asin(Mth.clamp(input.forward().y, -1.0D, 1.0D));
            // A positive heading error turns toward the left wing, so bank the left wing down into the turn
            double desiredBank = belowRotation ? 0.0D : Mth.clamp(yawError * 1.3D,
                    -MAX_BANK_RADIANS, MAX_BANK_RADIANS);
            double currentBank = Math.atan2(input.right().y, Math.max(1.0E-6D, input.up().y));

            double yaw = Mth.clamp(yawError * 0.55D
                    - input.angularVelocity().dot(worldUp) * 0.35D, -0.65D, 0.65D);
            double pitch = Mth.clamp(pitchError * 1.8D
                    - input.angularVelocity().dot(input.right()) * 0.55D, -1.0D, 1.0D);
            // Positive torque about the nose lifts the left wing and lowers the measured bank
            double roll = Mth.clamp((currentBank - desiredBank) * 1.6D
                    - input.angularVelocity().dot(input.forward()) * 0.55D, -1.0D, 1.0D);
            Vec3 torque = worldUp.scale(yaw)
                    .add(input.right().scale(pitch))
                    .add(input.forward().scale(roll));

            double distance = input.target().distanceTo(input.position());
            double desiredSpeed = Math.max(0.35D, targetSpeed(input, distance));
            // Keep flying speed until the final approach instead of slowing toward a stall
            if(distance > Math.max(turnRadius * 2.0D, input.tolerance() * 4.0D)){
                desiredSpeed = Math.max(desiredSpeed, input.targetSpeed() * MIN_AIRSPEED_FRACTION);
            }
            double throttle = belowRotation ? 1.0D : Mth.clamp(0.28D + (desiredSpeed - speed) * 0.12D
                    + Math.max(0.0D, climbSlope) * 0.25D, 0.18D, 1.0D);
            if (input.avoidCollisions() && input.forwardClearance() < MIN_CLEARANCE * 2.0D) {
                throttle = Math.max(0.18D, throttle * 0.55D);
            }
            double driveStrength = input.hasPropulsionRequest()
                    ? speedControlLevel(input, desiredSpeed) : Math.abs(throttle);
            return new ControlOutput(input.forward().scale(throttle), torque,
                    false, 0.0D, 1.0D, driveStrength);
        }
    }

    // Get the target speed
    private static double targetSpeed(ScmControlMode.ControlInput input, double distance) {
        if (distance <= Math.max(0.01D, input.tolerance() * 0.1D)) {
            return 0.0D;
        }
        return Math.min(input.targetSpeed(),
                distance * Math.max(0.0D, input.distanceResponse()));
    }

    // Get the target speed after the runtime's physical stopping envelope.
    private static double safeTargetSpeed(ScmControlMode.ControlInput input, double distance) {
        double target = targetSpeed(input, distance);
        return Math.min(target, input.travelSpeedLimit());
    }

    // Convert the caller's safe speed envelope into a direction-independent
    // analogue setpoint. Unlike force error, this remains active at cruise.
    private static double speedControlLevel(
            ScmControlMode.ControlInput input,
            double desiredSpeed
    ) {
        if (!input.hasPropulsionRequest() || input.targetSpeed() <= 1.0E-5D) {
            return 0.0D;
        }
        return input.propulsion() * Mth.clamp(
                desiredSpeed / input.targetSpeed(), 0.0D, 1.0D);
    }

    // Convert a direct propulsion request into a progressive acceleration or
    // braking command. A schedule throttle is a maximum actuator request, not
    // a request to hold every acceleration group wide open until the last
    // possible braking tick. Tracking the lower of the route speed and the
    // runtime's stopping envelope gives a craft time to settle at a dock
    // rather than over-shooting and attempting a wide recovery turn.
    private static double propulsionDemand(
            ScmControlMode.ControlInput input,
            double travelSpeed,
            double desiredSpeed
    ) {
        double limit = Math.min(Math.max(0.0D, desiredSpeed), input.travelSpeedLimit());
        if (limit <= 1.0E-4D) {
            return Mth.clamp(-travelSpeed * 0.45D, -1.0D, 0.0D);
        }
        double error = limit - travelSpeed;
        // Keep full requested throttle while materially below the speed goal,
        // then taper across the last quarter of the requested speed. This
        // avoids an abrupt full-power/full-brake oscillation for high-thrust
        // assemblies, while preserving normal acceleration from rest.
        double accelerationBand = Math.max(0.35D, limit * 0.25D);
        if (error >= 0.0D) {
            return input.propulsion() * Mth.clamp(error / accelerationBand, 0.0D, 1.0D);
        }
        // When momentum has already exceeded the planned speed, return an
        // opposing physical correction. The host routes its independent
        // Deceleration channel; this value never changes the selected gear.
        double brakingBand = Math.max(0.25D, limit * 0.15D);
        return -Mth.clamp(-error / brakingBand, 0.0D, 1.0D);
    }

    // Handle legged locomotion body guidance
    private static final class LeggedMode implements ScmControlMode {
        private final GroundSeaMode ground = new GroundSeaMode();

        // Get the id
        @Override
        public ResourceLocation id() {
            return IK_ID;
        }

        // Get the legged mode display name
        @Override
        public String displayName() {
            return "IK";
        }

        // Reuse ground guidance while the host applies each solved limb target
        @Override
        public ControlOutput navigate(ControlInput input) {
            return ground.navigate(input);
        }
    }

    // Get the signed angle
    private static double signedAngle(Vec3 from, Vec3 to, Vec3 normal) {
        Vec3 first = normalize(from, Vec3.ZERO);
        Vec3 second = normalize(to, first);
        return Math.atan2(normal.dot(first.cross(second)),
                Mth.clamp(first.dot(second), -1.0D, 1.0D));
    }

    // Get the horizontal
    private static Vec3 horizontal(Vec3 val) {
        return normalize(new Vec3(val.x, 0.0D, val.z), Vec3.ZERO);
    }

    // Normalize the SCM builtin control modes
    private static Vec3 normalize(Vec3 val, Vec3 fallback) {
        if (val != null && val.lengthSqr() > 1.0E-12D) {
            return val.normalize();
        }
        return fallback != null && fallback.lengthSqr() > 1.0E-12D
                ? fallback.normalize() : Vec3.ZERO;
    }
}
