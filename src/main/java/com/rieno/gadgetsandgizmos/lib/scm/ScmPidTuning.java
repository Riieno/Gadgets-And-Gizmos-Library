package com.rieno.gadgetsandgizmos.lib.scm;

import net.minecraft.nbt.CompoundTag;
import java.util.LinkedHashMap;
import java.util.Map;

// Persist independent gain overrides while retaining the live controller's automatic values
public final class ScmPidTuning{
    public enum Loop{ LINEAR_POSITION, LINEAR_RECOVERY, LINEAR_VELOCITY, ANGULAR_POSITION, ANGULAR_RECOVERY, ANGULAR_VELOCITY }
    public enum Gain{ P, I, D }
    public record Override(boolean enabled, double value){
        public Override{
            if(!Double.isFinite(value) || value < 0 || value > 1_000_000) throw new IllegalArgumentException("Gain must be between 0 and 1000000");
        }
    }
    private final Map<String, Override> values = new LinkedHashMap<>();
    public static String key(Loop loop, int axis){
        if(axis < 0 || axis > 2) throw new IllegalArgumentException("Axis must be 0, 1 or 2");
        return loop.name().toLowerCase(java.util.Locale.ROOT) + "_" + "xyz".charAt(axis);
    }
    public Override override(Loop loop, int axis, Gain gain){ return values.getOrDefault(key(loop, axis) + "_" + gain.name(), new Override(false, 0)); }
    public boolean configured(Loop loop, int axis, Gain gain){ return values.containsKey(key(loop, axis) + "_" + gain.name()); }
    public double resolve(Loop loop, int axis, Gain gain, double automatic){
        var val = override(loop, axis, gain); return val.enabled() ? val.value() : automatic;
    }
    public void set(Loop loop, int axis, Gain gain, boolean enabled, double value){
        values.put(key(loop, axis) + "_" + gain.name(), new Override(enabled, value));
    }
    // Merge snapshots with a deterministic first-source priority
    public void fillMissing(ScmPidTuning source){ source.values.forEach(values::putIfAbsent); }
    public boolean sameValues(ScmPidTuning other){ return other != null && values.equals(other.values); }
    public boolean overridden(Loop loop, int axis){
        for(var gain : Gain.values()) if(override(loop, axis, gain).enabled()) return true;
        return false;
    }
    // Place two stable PD poles; integral action is disabled explicitly for this second-order design
    public void poles(Loop loop, int axis, double firstReal, double secondReal, double imaginary){
        if(!Double.isFinite(imaginary) || imaginary < 0) throw new IllegalArgumentException("Imaginary pole must be finite and nonnegative");
        var gains = imaginary == 0 ? ScmStateFeedback.ackermann(firstReal, secondReal)
                : ScmStateFeedback.conjugatePoles(firstReal, imaginary);
        set(loop, axis, Gain.P, true, gains.position()); set(loop, axis, Gain.I, true, 0); set(loop, axis, Gain.D, true, gains.rate());
    }
    public CompoundTag toTag(){
        var tag = new CompoundTag(); values.forEach((key, value) -> {
            var entry = new CompoundTag(); entry.putBoolean("Override", value.enabled()); entry.putDouble("Value", value.value()); tag.put(key, entry);
        }); return tag;
    }
    public static ScmPidTuning fromTag(CompoundTag tag){
        var tuning = new ScmPidTuning();
        for(var loop : Loop.values()) for(int axis = 0; axis < 3; axis++) for(var gain : Gain.values()){
            String key = key(loop, axis) + "_" + gain.name(); if(!tag.contains(key)) continue;
            var entry = tag.getCompound(key);
            try{ tuning.set(loop, axis, gain, entry.getBoolean("Override"), entry.getDouble("Value")); }
            catch(IllegalArgumentException ignored){}
        }
        return tuning;
    }
}
