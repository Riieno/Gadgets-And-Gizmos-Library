package com.rieno.gadgetsandgizmos.lib.client.render;

import net.minecraft.world.phys.Vec3;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.ToDoubleFunction;

// Build continuous trail geometry before neighbouring nozzles share a draw volume.
public final class WorldPlumeMesh{
    private WorldPlumeMesh(){}
    public static <T> void append(List<PlumeVolumeMerger.Volume<T>> input, WorldPlumeTrail<T> trail, double time,
            Vec3 origin, ToDoubleFunction<T> radius, ToDoubleFunction<T> opacity, ToDoubleFunction<T> reach,
            PlumeVolumeMerger.Materials<T> materials, BiPredicate<Vec3,Vec3> blocked){
        int firstSegment=input.size();
        Vec3 previous = origin;
        float previousProgress = 0;
        double previousAge = 0;
        boolean connected = trail.power() > 0.005F;
        WorldPlumeTrail.Particle<T> oldest = null;
        for(var particle : trail.particles(time)){
            Vec3 point = trail.clip(previous, particle.position());
            if(connected && particle.age() - previousAge <= 1.5 && (blocked == null || !blocked.test(previous, point))){
                addSegment(input, firstSegment, previous, point, previousProgress, particle.progress(),
                        particle.appearance(), particle.power(),radius,opacity,materials);
            }
            previous = point;
            previousProgress = particle.progress();
            previousAge = particle.age();
            connected = true;
            oldest = particle;
        }
        if(oldest != null){
            T style = oldest.appearance();
            double remaining = Math.min(1, WorldPlumeTrail.LIFETIME * oldest.power() - oldest.age());
            Vec3 end = previous.add(oldest.direction().scale(reach.applyAsDouble(style) / WorldPlumeTrail.LIFETIME * remaining));
            end = trail.clip(previous, end);
            if(blocked == null || !blocked.test(previous, end)){
                addSegment(input, firstSegment, previous, end, previousProgress, 1, style, oldest.power(),radius,opacity,materials);
            }
        }
    }

    private static <T> void addSegment(List<PlumeVolumeMerger.Volume<T>> input, int firstSegment,
                                   Vec3 from, Vec3 to, float start, float end, T style, float power, ToDoubleFunction<T> radius, ToDoubleFunction<T> opacityValue, PlumeVolumeMerger.Materials<T> materials){
        float length = (float)to.distanceTo(from);
        float opacity = (float)opacityValue.applyAsDouble(style)*power;
        if(length <= 1.0E-4F || opacity <= .001F) return;
        float width = (float)radius.applyAsDouble(style);
        var volume = new PlumeVolumeMerger.Volume<>(from,to,width,width,start,end,opacity,width*width,1,style);
        if(input.size() > firstSegment){
            var compacted = PlumeVolumeMerger.coalesce(input.getLast(), volume,materials);
            if(compacted != null){
                input.set(input.size() - 1, compacted);
                return;
            }
        }
        input.add(volume);
    }
}
