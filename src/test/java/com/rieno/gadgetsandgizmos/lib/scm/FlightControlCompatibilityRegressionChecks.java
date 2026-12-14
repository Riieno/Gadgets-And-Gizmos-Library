package com.rieno.gadgetsandgizmos.lib.scm;

import com.rieno.gadgetsandgizmos.lib.compat.flightcontrol.FlightControlScmTuning;
import com.rieno.gadgetsandgizmos.lib.control.NativeBlockSettings;
import com.rieno.gadgetsandgizmos.lib.graph.GraphBlockSettings;
import com.rieno.gadgetsandgizmos.lib.graph.GraphValue;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static com.rieno.gadgetsandgizmos.lib.scm.ScmPidTuning.*;

// Verify native ABI growth, GUI/graph reconciliation and temporary PD overrides without a running world
public final class FlightControlCompatibilityRegressionChecks{
    private static final ScmOrientation FRAME = new ScmOrientation(Direction.NORTH, Direction.UP);

    private FlightControlCompatibilityRegressionChecks(){}

    public static void main(String[] args) throws Exception{
        nativeSetters();
        nativeCapture();
        enumIndices();
        graphAndGui();
        nativeGains();
        rotatedGains();
        temporaryOverrides();
        stableIntegrals();
        System.out.println("All eight Flight Control compatibility regression checks passed.");
    }

    public enum Mode{
        LEVEL, HOLD_CURRENT, LEVEL_NO_YAW;
        public int controlIndex(){ return this == LEVEL ? 1 : this == HOLD_CURRENT ? 2 : 0; }
    }

    public static class OldMouse{
        public boolean enabled;
        public Mode mode;
        public double gain;
        public void setConfig(boolean enabled, Mode mode, double gain){ this.enabled = enabled; this.mode = mode; this.gain = gain; }
    }

    public static class NewMouse{
        public boolean enabled;
        public Mode mode;
        public double gain;
        public int targetReticleColor = 0x14FF00, aircraftReticleColor = 0xABCDEF;
        public void setConfig(boolean enabled, Mode mode, double gain, int target, int aircraft){
            this.enabled = enabled; this.mode = mode; this.gain = gain; targetReticleColor = target; aircraftReticleColor = aircraft;
        }
    }

    private static void nativeSetters() throws Exception{
        var values = List.of(GraphValue.bool(true), GraphValue.string("hold_current"), GraphValue.number(6.5));
        var tail = List.of("targetReticleColor", "aircraftReticleColor");
        OldMouse old = new OldMouse(); NewMouse current = new NewMouse();
        NativeBlockSettings.configure(old, "setConfig", values, tail);
        NativeBlockSettings.configure(current, "setConfig", values, tail);
        require(old.enabled && old.mode == Mode.HOLD_CURRENT && old.gain == 6.5, "Legacy configuration did not apply");
        require(current.enabled && current.mode == Mode.HOLD_CURRENT && current.gain == 6.5, "Extended configuration did not apply");
        require(current.targetReticleColor == 0x14FF00 && current.aircraftReticleColor == 0xABCDEF, "New native settings were reset");
        try{
            NativeBlockSettings.configure(current, "setConfig", List.of(GraphValue.bool(false), GraphValue.string("invalid"), GraphValue.number(1)), tail);
            throw new AssertionError("Invalid enum was accepted");
        }catch(IllegalArgumentException expected){ require(current.enabled && current.gain == 6.5, "Invalid configuration partially changed the block"); }
        System.out.println("PASS: Legacy and extended native setters apply controls while preserving added settings");
    }

    private static void enumIndices(){
        require(NativeBlockSettings.enumIndex(Mode.LEVEL_NO_YAW) == 0 && Mode.LEVEL_NO_YAW.ordinal() == 2,
                "Native control indices were confused with enum ordinals");
        require(NativeBlockSettings.enumIndex(Direction.UP) == Direction.UP.ordinal(), "Ordinal fallback changed ordinary enums");
        System.out.println("PASS: Native mode control indices round-trip independently of enum order");
    }

    public static class OldBuilder{
        public String captureAfnChannel(int revision, String name){ return revision + ":" + name; }
    }

    public static class NewBuilder{
        private String captureAfnChannel(int revision, String name){ throw new AssertionError("Private native API must not be called"); }
        public String saveAfnChannel(long config, int probe, int index, String name, boolean delete){
            require(config == 17 && probe == 9 && index == -1 && !delete, "Native revision guards or append semantics were lost");
            return probe + ":" + name;
        }
    }

    private static void nativeCapture(){
        require("9:target".equals(com.rieno.gadgetsandgizmos.lib.compat.flightcontrol.FlightControlNativeAccess
                .captureAfnChannel(new OldBuilder(), 17, 9, "target")), "Legacy AFN capture failed");
        require("9:target".equals(com.rieno.gadgetsandgizmos.lib.compat.flightcontrol.FlightControlNativeAccess
                .captureAfnChannel(new NewBuilder(), 17, 9, "target")), "Current public AFN capture failed");
        System.out.println("PASS: AFN capture uses public versioned APIs and preserves native revision guards");
    }

    private static void graphAndGui(){
        GraphBlockSettings settings = new GraphBlockSettings();
        Map<String, GraphValue> defaults = Map.of("kp", GraphValue.number(5));
        var first = settings.reconcile(defaults, Map.of("kp", GraphValue.number(8)), defaults, Set.of());
        require(first.graphUpdates().get("kp").asNumber() == 8 && first.blockUpdates().isEmpty(), "Binding reset an existing GUI setting");
        var graph = settings.reconcile(Map.of("kp", GraphValue.number(12)), Map.of("kp", GraphValue.number(8)), defaults, Set.of());
        require(graph.blockUpdates().get("kp").asNumber() == 12, "Edited node setting did not reach the block");
        var gui = settings.reconcile(Map.of("kp", GraphValue.number(12)), Map.of("kp", GraphValue.number(9)), defaults, Set.of());
        require(gui.graphUpdates().get("kp").asNumber() == 9, "Native GUI change did not reach the node");
        var wired = settings.reconcile(Map.of("kp", GraphValue.number(12)), Map.of("kp", GraphValue.number(9)), defaults, Set.of("kp"));
        require(wired.blockUpdates().get("kp").asNumber() == 12, "Wired graph input lost control of its setting");
        System.out.println("PASS: Binding, node edits, native GUI edits and wired settings reconcile in both directions");
    }

    private static void nativeGains(){
        ScmPidTuning tuning = new ScmPidTuning();
        FlightControlScmTuning.append(tuning, "attitude_hold", Map.of("enabled", GraphValue.bool(true),
                "mode", GraphValue.string("level_no_yaw"), "kp", GraphValue.number(7), "kd", GraphValue.number(3)), FRAME);
        require(tuning.resolve(Loop.ANGULAR_POSITION, 0, Gain.P, 1) == 7, "Attitude gain missed angular position control");
        require(tuning.resolve(Loop.ANGULAR_RECOVERY, 2, Gain.D, 1) == 3, "Attitude gain missed angular recovery control");
        require(!tuning.overridden(Loop.ANGULAR_POSITION, 1), "Level-no-yaw tuned an excluded yaw axis");
        FlightControlScmTuning.append(tuning, "altitude_hold", Map.of("enabled", GraphValue.bool(true), "kp", GraphValue.number(8), "kd", GraphValue.number(4)), FRAME);
        require(tuning.resolve(Loop.LINEAR_POSITION, 1, Gain.P, 1) == 8 && !tuning.overridden(Loop.LINEAR_POSITION, 0), "Altitude gains affected unrelated axes");
        FlightControlScmTuning.append(tuning, "altitude_hold", Map.of("enabled", GraphValue.bool(true), "kp", GraphValue.number(99), "kd", GraphValue.number(99)), FRAME);
        require(tuning.resolve(Loop.LINEAR_POSITION, 1, Gain.P, 1) == 8, "Source priority changed during sampling");
        var disabled = new ScmPidTuning();
        FlightControlScmTuning.append(disabled, "altitude_hold", Map.of("enabled", GraphValue.bool(false), "kp", GraphValue.number(99), "kd", GraphValue.number(99)), FRAME);
        require(!disabled.overridden(Loop.LINEAR_POSITION, 1), "Disabled controller changed SCM tuning");
        System.out.println("PASS: Native PD gains tune the matching SCM/LQR feedback channels with stable priority");
    }

    private static void rotatedGains(){
        for(Direction forward : Direction.values()) for(Direction up : Direction.values()){
            if(!ScmOrientation.isValid(forward, up)) continue;
            ScmOrientation frame = new ScmOrientation(forward, up);
            ScmPidTuning tuning = new ScmPidTuning();
            FlightControlScmTuning.append(tuning, "velocity_coupler", Map.of("enabled", GraphValue.bool(true),
                    "kp_x", GraphValue.number(2), "kd_x", GraphValue.number(0),
                    "kp_y", GraphValue.number(3), "kd_y", GraphValue.number(0),
                    "kp_z", GraphValue.number(4), "kd_z", GraphValue.number(0)), frame);
            for(int axis = 0; axis < 3; axis++){
                Vec3 body = frame.toBody(axis == 0 ? new Vec3(1, 0, 0) : axis == 1 ? new Vec3(0, 1, 0) : new Vec3(0, 0, 1));
                int index = Math.abs(body.x) > 0.5 ? 0 : Math.abs(body.y) > 0.5 ? 1 : 2;
                require(tuning.resolve(Loop.LINEAR_VELOCITY, index, Gain.P, 1) == axis + 2, "Native gain axis was lost in a rotated craft frame");
            }
        }
        System.out.println("PASS: Native per-axis gains follow all 24 supported craft frames");
    }

    private static void temporaryOverrides(){
        ScmPidTuning profile = new ScmPidTuning();
        profile.set(Loop.LINEAR_POSITION, 1, Gain.P, true, 9);
        var saved = profile.toTag();
        ScmPidController controller = new ScmPidController(); controller.tuning(profile);
        ScmPidTuning external = new ScmPidTuning();
        external.set(Loop.LINEAR_POSITION, 1, Gain.P, true, 5); external.set(Loop.LINEAR_POSITION, 1, Gain.D, true, 2);
        controller.externalTuning(external); controller.beginTick(1);
        double nativeOutput = controller.apply(Loop.LINEAR_POSITION, new Vec3(0, 1, 0), 2, 3, 1, 1, 42, 100, 100, 1);
        require(nativeOutput == 4, "Native feedback gains did not affect the live SCM controller");
        controller.externalTuning(new ScmPidTuning()); controller.beginTick(2);
        double restored = controller.apply(Loop.LINEAR_POSITION, new Vec3(0, 1, 0), 2, 3, 1, 1, 42, 100, 100, 1);
        require(restored == 15 && profile.toTag().equals(saved), "Removing native tuning failed to restore the saved profile");
        System.out.println("PASS: Removing the FC source restores saved SCM gains without modifying the profile");
    }

    private static void stableIntegrals(){
        ScmPidTuning profile = new ScmPidTuning(); profile.set(Loop.LINEAR_POSITION, 1, Gain.I, true, 1);
        ScmPidTuning nativeTuning = new ScmPidTuning(); nativeTuning.set(Loop.LINEAR_POSITION, 1, Gain.P, true, 1);
        ScmPidController controller = new ScmPidController(); controller.tuning(profile);
        controller.externalTuning(nativeTuning); controller.beginTick(1);
        require(controller.apply(Loop.LINEAR_POSITION, new Vec3(0, 1, 0), 1, 0, 1, 0, 0, 100, 100, 1) == 2, "Initial integral was not applied");
        controller.externalTuning(ScmPidTuning.fromTag(nativeTuning.toTag())); controller.beginTick(2);
        require(controller.apply(Loop.LINEAR_POSITION, new Vec3(0, 1, 0), 1, 0, 1, 0, 0, 100, 100, 1) == 3, "Identical native snapshots reset integral history");
        System.out.println("PASS: Identical native snapshots preserve SCM integral state");
    }

    private static void require(boolean condition, String message){ if(!condition) throw new AssertionError(message); }
}
