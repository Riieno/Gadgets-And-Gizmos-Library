package com.rieno.gadgetsandgizmos.lib.client.render;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;

// Retain a small emission history whose released particles never inherit later nozzle movement.
public final class WorldPlumeTrail<T>{
    public static final double LIFETIME = 10;
    private static final double INTERVAL = 1;
    private static final double RISE_TIME = 1.2;
    private static final double FALL_TIME = 6;
    private final List<Emission<T>> emissions = new ArrayList<>();
    private double lastTime = Double.NaN;
    private double nextEmission;
    private Vec3 lastOrigin = Vec3.ZERO;
    private Vec3 lastDirection = new Vec3(0, 1, 0);
    private float power;
    private Clipper clipper;

    @FunctionalInterface public interface Clipper{
        Vec3 clip(Vec3 from, Vec3 to);
    }

    private record Emission<T>(Vec3 origin, Vec3 velocity, double born, float power, T appearance){}

    public record Particle<T>(Vec3 position, Vec3 direction, double age, float progress, float power, T appearance){}

    // Advance in game ticks; reach is the full-power distance travelled during one particle lifetime.
    public void update(double time, Vec3 origin, Vec3 direction, float targetPower, float reach,
                       T appearance, BiPredicate<Vec3, Vec3> blocked){
        clipper = null;
        updateHistory(time, origin, direction, targetPower, reach, appearance, blocked);
    }

    // Retain particles at their collision cap until their normal lifetime expires
    public void updateClipped(double time, Vec3 origin, Vec3 direction, float targetPower, float reach,
                              T appearance, Clipper clipper){
        this.clipper = clipper;
        updateHistory(time, origin, direction, targetPower, reach, appearance, null);
    }

    private void updateHistory(double time, Vec3 origin, Vec3 direction, float targetPower, float reach,
                               T appearance, BiPredicate<Vec3, Vec3> blocked){
        if(!Double.isFinite(time) || !Float.isFinite(targetPower + reach)
                || !finite(origin) || !finite(direction) || direction.lengthSqr() < 1.0E-8 || reach <= 0) return;
        targetPower = Math.clamp(targetPower, 0, 1);
        direction = direction.normalize();
        if(!Double.isFinite(lastTime) || origin.distanceToSqr(lastOrigin) > 4096){
            emissions.clear();
            power = 0;
            lastTime = time;
            nextEmission = time + INTERVAL;
            lastOrigin = origin;
            lastDirection = direction;
        }
        // Rebase a corrected caller clock without moving released exhaust or restarting power.
        if(time < lastTime){
            double correction = time - lastTime;
            for(int idx = 0; idx < emissions.size(); idx++){
                Emission<T> emission = emissions.get(idx);
                emissions.set(idx, new Emission<>(emission.origin(), emission.velocity(), emission.born() + correction,
                        emission.power(), emission.appearance()));
            }
            nextEmission += correction;
            lastTime = time;
        }
        double elapsed = time - lastTime;
        if(elapsed <= 0) return;
        float previousPower = power;
        double response = targetPower > previousPower ? RISE_TIME : FALL_TIME;
        power = approach(previousPower, targetPower, elapsed, response);
        // Catch up only the surviving lifetime after a long frame, retaining the emission cadence.
        if(nextEmission < time - LIFETIME){
            nextEmission += Math.ceil((time - LIFETIME - nextEmission) / INTERVAL) * INTERVAL;
        }
        for(double born = nextEmission; born <= time; born += INTERVAL){
            double fraction = Math.clamp((born - lastTime) / elapsed, 0, 1);
            float emittedPower = approach(previousPower, targetPower, born - lastTime, response);
            if(emittedPower > 0.005F){
                Vec3 at = lastOrigin.lerp(origin, fraction);
                Vec3 axis = lastDirection.lerp(direction, fraction).normalize();
                if(axis.lengthSqr() < 1.0E-8) axis = direction;
                emissions.add(new Emission<>(at, axis.scale(reach / LIFETIME), born, emittedPower, appearance));
            }
            nextEmission = born + INTERVAL;
        }
        double previousTime = lastTime;
        emissions.removeIf(emission -> {
            double age = time - emission.born();
            if(age >= LIFETIME * emission.power()) return true;
            if(blocked == null) return false;
            Vec3 from = position(emission, Math.max(previousTime, emission.born()));
            Vec3 to = position(emission, time);
            return blocked.test(from, to);
        });
        lastTime = time;
        lastOrigin = origin;
        lastDirection = direction;
    }

    // Return newest particles first, with appearance values captured at their release.
    public List<Particle<T>> particles(double time){
        List<Particle<T>> result = new ArrayList<>(emissions.size());
        for(int idx = emissions.size() - 1; idx >= 0; idx--){
            Emission<T> emission = emissions.get(idx);
            double age = time - emission.born();
            if(age < 0 || age >= LIFETIME * emission.power()) continue;
            Vec3 position = position(emission, time);
            if(clipper != null){
                Vec3 end = clip(emission.origin(), emission.origin().add(emission.velocity().scale(LIFETIME * emission.power())));
                Vec3 axis = emission.velocity().normalize();
                double distance = Math.max(0, end.subtract(emission.origin()).dot(axis));
                if(position.subtract(emission.origin()).dot(axis) > distance) position = emission.origin().add(axis.scale(distance));
            }
            result.add(new Particle<>(position, emission.velocity().normalize(), age,
                    (float) (age / (LIFETIME * emission.power())), emission.power(), emission.appearance()));
        }
        return result;
    }

    public float power(){ return power; }

    Vec3 clip(Vec3 from, Vec3 to){ return clipper == null ? to : clipper.clip(from, to); }

    public boolean finished(){ return power <= 0.005F && emissions.isEmpty(); }

    private static float approach(float from, float to, double elapsed, double response){
        return (float) (to + (from - to) * Math.exp(-elapsed / response));
    }

    private static <T> Vec3 position(Emission<T> emission, double time){
        return emission.origin().add(emission.velocity().scale(Math.max(0, time - emission.born())));
    }

    private static boolean finite(Vec3 point){
        return point != null && Double.isFinite(point.x + point.y + point.z);
    }
}
