package com.rieno.gadgetsandgizmos.lib.geometry;

import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import java.util.Objects;

// Ease changes of rotation frame without delaying motion within the current frame.
public final class OrientationTransition{
    private final double duration;
    private final Quaterniond target = new Quaterniond(), correction = new Quaterniond();
    private @Nullable Object frame;
    private double started = Double.NEGATIVE_INFINITY, updated = Double.NEGATIVE_INFINITY;
    public OrientationTransition(double duration){
        if(!Double.isFinite(duration) || duration <= 0) throw new IllegalArgumentException("Transition duration must be positive and finite");
        this.duration = duration;
    }
    // Time uses the caller's simulation ticks; null frame/target means ordinary world orientation.
    public void update(@Nullable Object nextFrame, @Nullable Quaterniondc nextTarget, double time){
        if(!Double.isFinite(time) || (nextFrame == null) != (nextTarget == null)) throw new IllegalArgumentException("Invalid orientation frame or time");
        Quaterniond next = nextTarget == null ? new Quaterniond() : normalized(nextTarget);
        if(time < updated) reset();
        if(!Objects.equals(frame, nextFrame)){
            Quaterniond current = sample(time);
            correction.set(current == null ? new Quaterniond() : current).mul(new Quaterniond(next).conjugate()).normalize();
            frame = nextFrame;
            started = time;
        }
        target.set(next);
        updated = time;
    }
    public @Nullable Quaterniond sample(double time){ return sample(frame == null ? null : target, time); }
    // Release a completed frame between ticks so substeps cannot mix rotated and ordinary anchors
    public @Nullable Quaterniond sampleTick(double tick, double partialTick){
        return sampleTick(frame == null ? null : target, tick, partialTick);
    }
    public @Nullable Quaterniond sampleTick(@Nullable Quaterniondc pose, double tick, double partialTick){
        Quaterniond sampled = sample(pose, tick + Math.clamp(partialTick, 0, 1));
        return sampled == null && sample(tick) != null ? new Quaterniond() : sampled;
    }
    // Render poses may refine the target while sharing the logical transition's start and progress.
    public @Nullable Quaterniond sample(@Nullable Quaterniondc pose, double time){
        if(!Double.isFinite(time)) throw new IllegalArgumentException("Transition time must be finite");
        double progress = Math.clamp((time - started) / duration, 0, 1);
        if(frame == null && progress >= 1) return null;
        Quaterniond next = pose == null ? new Quaterniond() : normalized(pose);
        if(progress >= 1) return next;
        double eased = progress * progress * (3 - 2 * progress);
        return new Quaterniond(correction).slerp(new Quaterniond(), eased).mul(next).normalize();
    }
    public void reset(){
        frame = null; target.identity(); correction.identity();
        started = Double.NEGATIVE_INFINITY; updated = Double.NEGATIVE_INFINITY;
    }
    private static Quaterniond normalized(Quaterniondc rotation){
        if(!Double.isFinite(rotation.x()) || !Double.isFinite(rotation.y()) || !Double.isFinite(rotation.z())
                || !Double.isFinite(rotation.w()) || !Double.isFinite(rotation.lengthSquared()) || rotation.lengthSquared() < 1E-18)
            throw new IllegalArgumentException("Orientation must be a finite nonzero quaternion");
        return new Quaterniond(rotation).normalize();
    }
}
