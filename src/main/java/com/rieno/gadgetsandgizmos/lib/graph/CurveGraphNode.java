package com.rieno.gadgetsandgizmos.lib.graph;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;

// Sample editable curves and advance pulse-selected progress without owning a graph runtime
public final class CurveGraphNode{
    public static final double DEFAULT_MINIMUM = 0;
    public static final double DEFAULT_MAXIMUM = 1;
    public static final double DEFAULT_SPEED = .1;
    public static final String RESET_ON_PULSE = "reset_on_pulse";
    public static final String REVERSE = "reverse";
    public static final Playback IDLE = new Playback(0, 0, false, false);

    private CurveGraphNode(){}

    public static GraphNodeDefinition definition(String id){
        return new GraphNodeDefinition(id, "math", GraphPortOrder.ports("exec", "exec", "value", "number",
                "min", "number", "max", "number", "speed", "number", RESET_ON_PULSE, "boolean", REVERSE, "boolean"),
                GraphPortOrder.ports("exec", "exec", "value", "number"), true);
    }

    // Fill missing defaults without changing authored control points or values
    public static void initialize(CompoundTag data){
        if(data.getString("CurveType").isBlank()) data.putString("CurveType", "linear");
        CompoundTag defaults = data.getCompound("Defaults");
        putDefault(defaults, "value", "number", DEFAULT_MAXIMUM);
        putDefault(defaults, "min", "number", DEFAULT_MINIMUM);
        putDefault(defaults, "max", "number", DEFAULT_MAXIMUM);
        putDefault(defaults, "speed", "number", DEFAULT_SPEED);
        putDefault(defaults, RESET_ON_PULSE, "boolean", false);
        putDefault(defaults, REVERSE, "boolean", false);
        data.put("Defaults", defaults);
        if(data.contains("Points", Tag.TAG_LIST)) return;
        ListTag points = new ListTag();
        for(int idx = 0; idx < 2; idx++){
            CompoundTag point = new CompoundTag();
            point.putDouble("X", idx);
            point.putDouble("Y", idx);
            points.add(point);
        }
        data.put("Points", points);
    }

    // Enabling one authored mode clears the other; connected inputs use Reverse precedence in pulse
    public static String synchronizeModes(CompoundTag data, String enabledPort){
        if(!RESET_ON_PULSE.equals(enabledPort) && !REVERSE.equals(enabledPort)) return "";
        if(!GraphInputDefaults.booleanValue(data, enabledPort, false)) return "";
        String other = REVERSE.equals(enabledPort) ? RESET_ON_PULSE : REVERSE;
        CompoundTag defaults = data.getCompound("Defaults");
        defaults.remove(other);
        putDefault(defaults, other, "boolean", false);
        data.put("Defaults", defaults);
        return other;
    }

    // Reverse alternates between the requested percentage and zero, starting forward
    public static Playback pulse(Playback previous, double target, boolean resetOnPulse, boolean reverse){
        Playback prev = previous == null ? IDLE : previous;
        boolean forward = !reverse || !prev.reverse() || !prev.forward();
        return new Playback(resetOnPulse && !reverse ? 0 : prev.progress(),
                reverse && !forward ? 0 : target, reverse, forward);
    }

    // Speed is progress per tick; zero or non-finite speed holds the current position
    public static Playback advance(Playback playback, double speed){
        Playback prev = playback == null ? IDLE : playback;
        double step = Double.isFinite(speed) ? Math.abs(speed) : 0;
        return new Playback(GraphTransitions.approach(prev.progress(), prev.target(), step),
                prev.target(), prev.reverse(), prev.forward());
    }

    // Evaluate linear or smooth control points at a normalized horizontal position
    public static double evaluate(CompoundTag data, double pos){
        pos = progress(pos, 0);
        var points = data.getList("Points", Tag.TAG_COMPOUND);
        if(points.isEmpty()) return pos;
        CompoundTag first = points.getCompound(0);
        if(pos <= first.getDouble("X")) return first.getDouble("Y");
        for(int idx = 1; idx < points.size(); idx++){
            CompoundTag prev = points.getCompound(idx - 1);
            CompoundTag next = points.getCompound(idx);
            if(pos > next.getDouble("X")) continue;
            double span = next.getDouble("X") - prev.getDouble("X");
            double amount = span == 0 ? 0 : (pos - prev.getDouble("X")) / span;
            if(!"bezier".equals(data.getString("CurveType"))) return Mth.lerp(amount, prev.getDouble("Y"), next.getDouble("Y"));
            CompoundTag before = points.getCompound(Math.max(0, idx - 2));
            CompoundTag after = points.getCompound(Math.min(points.size() - 1, idx + 1));
            double t2 = amount * amount;
            double t3 = t2 * amount;
            double val = (2 * t3 - 3 * t2 + 1) * prev.getDouble("Y")
                    + (t3 - 2 * t2 + amount) * slope(before, next) * span
                    + (-2 * t3 + 3 * t2) * next.getDouble("Y")
                    + (t3 - t2) * slope(prev, after) * span;
            return Mth.clamp(val, 0, 1);
        }
        return points.getCompound(points.size() - 1).getDouble("Y");
    }

    // Progress selects X; the curve's Y maps independently across the full output range
    public static double sample(CompoundTag data, double pos, double minimum, double maximum){
        double min = finiteOrDefault(minimum, DEFAULT_MINIMUM);
        double max = finiteOrDefault(maximum, DEFAULT_MAXIMUM);
        double lower = Math.min(min, max);
        double upper = Math.max(min, max);
        return GraphTransitions.interpolate(lower, upper, evaluate(data, pos));
    }

    // Retain amplitude mapping for callers of the earlier curve API
    public static double mapValue(CompoundTag data, double pos, double val, double minimum, double maximum){
        double min = finiteOrDefault(minimum, DEFAULT_MINIMUM);
        double max = finiteOrDefault(maximum, DEFAULT_MAXIMUM);
        double lower = Math.min(min, max);
        double upper = Math.max(min, max);
        return sample(data, pos, lower, Mth.clamp(finiteOrDefault(val, upper), lower, upper));
    }

    public record Playback(double progress, double target, boolean reverse, boolean forward){
        public Playback{
            progress = CurveGraphNode.progress(progress, 0);
            target = CurveGraphNode.progress(target, 1);
        }

        public boolean moving(){ return progress != target; }
    }

    private static double progress(double val, double fallback){ return Mth.clamp(finiteOrDefault(val, fallback), 0, 1); }
    private static double finiteOrDefault(double val, double fallback){ return Double.isFinite(val) ? val : fallback; }

    private static double slope(CompoundTag from, CompoundTag to){
        double span = to.getDouble("X") - from.getDouble("X");
        return span == 0 ? 0 : (to.getDouble("Y") - from.getDouble("Y")) / span;
    }

    private static void putDefault(CompoundTag defaults, String port, String type, Object value){
        if(defaults.contains(port, Tag.TAG_COMPOUND)) return;
        CompoundTag val = new CompoundTag();
        CompoundTag payload = new CompoundTag();
        val.putString("Type", type);
        if(value instanceof Number num) payload.putDouble("Value", num.doubleValue());
        else payload.putBoolean("Value", Boolean.TRUE.equals(value));
        val.put("Payload", payload);
        defaults.put(port, val);
    }
}
