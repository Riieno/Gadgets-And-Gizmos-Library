package com.rieno.gadgetsandgizmos.lib.compat.flightcontrol;

import com.rieno.gadgetsandgizmos.lib.graph.GraphValue;
import com.rieno.gadgetsandgizmos.lib.scm.ScmOrientation;
import com.rieno.gadgetsandgizmos.lib.scm.ScmPidTuning;
import net.minecraft.world.phys.Vec3;
import java.util.Map;
import static com.rieno.gadgetsandgizmos.lib.scm.ScmPidTuning.*;

// Translate native PD settings into temporary SCM feedback gains without claiming native block links
public final class FlightControlScmTuning{
    private FlightControlScmTuning(){}

    public static boolean supports(String block){
        return switch(block){
            case "attitude_hold", "altitude_hold", "velocity_coupler", "angular_velocity_coupler",
                    "mouse_flight_controller", "creative_flight_control_computer" -> true;
            default -> false;
        };
    }

    // Call in source-priority order; missing, disabled and unsupported settings leave existing tuning intact
    public static void append(ScmPidTuning result, String block, Map<String, GraphValue> values, ScmOrientation frame){
        if(!enabled(values, "enabled")) return;
        switch(block){
            case "attitude_hold" -> attitude(result, values, frame, "", "level_no_yaw".equals(text(values, "mode")),
                    !"off".equals(text(values, "mode")));
            case "altitude_hold" -> altitude(result, values, "");
            case "velocity_coupler" -> velocity(result, values, frame, "", Loop.LINEAR_VELOCITY);
            case "angular_velocity_coupler" -> velocity(result, values, frame, "", Loop.ANGULAR_VELOCITY);
            case "mouse_flight_controller" -> {
                String[] axes = {"pitch", "yaw", "roll"};
                for(int axis = 0; axis < 3; axis++) angular(result, mappedAxis(frame, axis), values,
                        axes[axis] + "_kp", axes[axis] + "_kd");
            }
            case "creative_flight_control_computer" -> {
                attitude(result, values, frame, "attitude_", number(values, "attitude_mode") == 0,
                        enabled(values, "attitude_default_enabled"));
                if(enabled(values, "altitude_default_enabled")) altitude(result, values, "altitude_");
                if(enabled(values, "velocity_default_enabled")) velocity(result, values, frame, "velocity_", Loop.LINEAR_VELOCITY);
                if(enabled(values, "angular_default_enabled")) velocity(result, values, frame, "angular_", Loop.ANGULAR_VELOCITY);
            }
            default -> {}
        }
    }

    private static void attitude(ScmPidTuning result, Map<String, GraphValue> values, ScmOrientation frame,
                                 String prefix, boolean ignoreYaw, boolean enabled){
        if(!enabled) return;
        for(int axis = 0; axis < 3; axis++) if(axis != 1 || !ignoreYaw)
            angular(result, mappedAxis(frame, axis), values, prefix + "kp", prefix + "kd");
    }

    private static void angular(ScmPidTuning result, int axis, Map<String, GraphValue> values, String p, String d){
        gains(result, Loop.ANGULAR_POSITION, axis, values, p, d);
        gains(result, Loop.ANGULAR_RECOVERY, axis, values, p, d);
    }

    // Native altitude gains refer to world height, matching SCM's vertical position/recovery channels
    private static void altitude(ScmPidTuning result, Map<String, GraphValue> values, String prefix){
        gains(result, Loop.LINEAR_POSITION, 1, values, prefix + "kp", prefix + "kd");
        gains(result, Loop.LINEAR_RECOVERY, 1, values, prefix + "kp", prefix + "kd");
    }

    private static void velocity(ScmPidTuning result, Map<String, GraphValue> values, ScmOrientation frame, String prefix, Loop loop){
        for(int axis = 0; axis < 3; axis++) gains(result, loop, mappedAxis(frame, axis), values,
                prefix + "kp_" + "xyz".charAt(axis), prefix + "kd_" + "xyz".charAt(axis));
    }

    private static int mappedAxis(ScmOrientation frame, int axis){
        Vec3 direction = frame.toBody(axis == 0 ? new Vec3(1, 0, 0) : axis == 1 ? new Vec3(0, 1, 0) : new Vec3(0, 0, 1));
        return Math.abs(direction.x) > 0.5 ? 0 : Math.abs(direction.y) > 0.5 ? 1 : 2;
    }

    private static void gains(ScmPidTuning result, Loop loop, int axis, Map<String, GraphValue> values, String p, String d){
        if(!values.containsKey(p) || !values.containsKey(d)) return;
        double kp = number(values, p), kd = number(values, d);
        if(!Double.isFinite(kp) || !Double.isFinite(kd) || kp < 0 || kd < 0 || kp > 1_000_000 || kd > 1_000_000) return;
        if(!result.configured(loop, axis, Gain.P)) result.set(loop, axis, Gain.P, true, kp);
        if(!result.configured(loop, axis, Gain.D)) result.set(loop, axis, Gain.D, true, kd);
    }

    private static boolean enabled(Map<String, GraphValue> values, String key){ return values.getOrDefault(key, GraphValue.bool(false)).asBoolean(); }
    private static double number(Map<String, GraphValue> values, String key){ return values.getOrDefault(key, GraphValue.number(0)).asNumber(); }
    private static String text(Map<String, GraphValue> values, String key){ return values.getOrDefault(key, GraphValue.string("")).asString(); }
}
