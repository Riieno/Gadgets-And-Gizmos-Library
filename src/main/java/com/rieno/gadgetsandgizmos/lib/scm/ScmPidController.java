package com.rieno.gadgetsandgizmos.lib.scm;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import java.util.LinkedHashMap;
import java.util.Map;
import static com.rieno.gadgetsandgizmos.lib.scm.ScmPidTuning.*;

// Apply per-host tuning without attaching mutable controller state to cached ship models
public final class ScmPidController{
    private ScmPidTuning tuning = new ScmPidTuning();
    private ScmPidTuning externalTuning = new ScmPidTuning();
    private final Map<String, Sample> samples = new LinkedHashMap<>();
    private final Map<String, Double> integrals = new LinkedHashMap<>();
    private final Map<String, Long> integrated = new LinkedHashMap<>();
    private record History(double error, double rate, long tick){}
    private final Map<String, History> history = new LinkedHashMap<>();
    private long tick;
    public record Sample(double automaticP, double automaticD, double p, double i, double d, double error, double output, long tick){}
    public void beginTick(long tick){ this.tick = tick; }
    public void tuning(ScmPidTuning tuning){
        this.tuning = java.util.Objects.requireNonNull(tuning); integrals.clear(); integrated.clear(); history.clear();
    }
    public void reset(){ samples.clear(); integrals.clear(); integrated.clear(); history.clear(); }
    // External controls replace only their declared gains and disappear when their source is removed
    public void externalTuning(ScmPidTuning tuning){
        java.util.Objects.requireNonNull(tuning);
        if(externalTuning.sameValues(tuning)) return;
        externalTuning = ScmPidTuning.fromTag(tuning.toTag());
        reset();
    }
    private double resolve(Loop loop, int axis, Gain gain, double automatic){
        return externalTuning.resolve(loop, axis, gain, tuning.resolve(loop, axis, gain, automatic));
    }
    private boolean overridden(Loop loop, int axis){
        return externalTuning.overridden(loop, axis) || tuning.overridden(loop, axis);
    }
    public Sample sample(Loop loop, int axis){ return samples.get(key(loop, axis)); }
    boolean overridden(Loop loop){
        for(int axis = 0; axis < 3; axis++) if(overridden(loop, axis)) return true;
        return false;
    }

    // Preserve the nonlinear automatic law until the player overrides a gain
    public double apply(Loop loop, Vec3 axis, double error, double rate, double automaticP, double automaticD,
                        double automaticOutput, double negativeAuthority, double positiveAuthority, double seconds){
        double requested = 0; boolean override = false;
        for(int idx = 0; idx < 3; idx++){
            double component = idx == 0 ? axis.x : idx == 1 ? axis.y : axis.z;
            if(Math.abs(component) < 1.0E-8) continue;
            String key = key(loop, idx);
            double componentError = error * component, componentRate = rate * component;
            if(loop == Loop.LINEAR_VELOCITY || loop == Loop.ANGULAR_VELOCITY){
                var prev = history.get(key);
                componentRate = prev == null || tick - prev.tick > 1 ? 0 : prev.tick == tick ? prev.rate : (prev.error - componentError) / seconds;
                history.put(key, new History(componentError, componentRate, tick));
            }
            double p = resolve(loop, idx, Gain.P, automaticP), i = resolve(loop, idx, Gain.I, 0),
                    d = resolve(loop, idx, Gain.D, automaticD);
            double integral = i == 0 ? 0 : integrals.getOrDefault(key, 0.0);
            if(i > 0 && integrated.getOrDefault(key, Long.MIN_VALUE) != tick){
                double bound = Math.max(positiveAuthority, negativeAuthority) / i;
                double next = Math.clamp(integral + error * component * seconds, -bound, bound);
                double demand = p * componentError - d * componentRate + i * next;
                if(Math.abs(demand) <= Math.max(positiveAuthority, negativeAuthority) || demand * error * component < 0) integral = next;
                integrals.put(key, integral); integrated.put(key, tick);
            }
            boolean manual = overridden(loop, idx); override |= manual;
            double output = manual ? p * componentError + i * integral - d * componentRate : automaticOutput * component;
            requested += output * component;
            samples.put(key, new Sample(automaticP, automaticD, p, i, d, error * component, output, tick));
        }
        return override ? Math.clamp(requested, -negativeAuthority, positiveAuthority) : automaticOutput;
    }
    public CompoundTag telemetry(){
        var tag = new CompoundTag();
        samples.forEach((key, sample) -> {
            var data = new CompoundTag(); data.putDouble("LiveP", sample.automaticP); data.putDouble("LiveI", 0); data.putDouble("LiveD", sample.automaticD);
            data.putDouble("P", sample.p); data.putDouble("I", sample.i); data.putDouble("D", sample.d);
            data.putDouble("Error", sample.error); data.putDouble("Output", sample.output); data.putLong("Tick", sample.tick);
            data.putBoolean("Active", tick - sample.tick <= 1); tag.put(key, data);
        }); return tag;
    }
}
