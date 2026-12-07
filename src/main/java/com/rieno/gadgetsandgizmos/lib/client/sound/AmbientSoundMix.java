package com.rieno.gadgetsandgizmos.lib.client.sound;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.Collection;

// Multiple rooms contribute the strongest audible level, never an additive stack.
public final class AmbientSoundMix{
    private AmbientSoundMix(){}
    public record Zone(AABB bounds, float range, float volume){}

    public static float volume(Vec3 listener, Collection<Zone> zones){
        float loudest = 0;
        for(var zone : zones){
            if(!Float.isFinite(zone.range()+zone.volume()) || zone.range() <= 0 || zone.volume() <= 0) continue;
            AABB box = zone.bounds();
            double dx = Math.max(Math.max(box.minX-listener.x,listener.x-box.maxX),0);
            double dy = Math.max(Math.max(box.minY-listener.y,listener.y-box.maxY),0);
            double dz = Math.max(Math.max(box.minZ-listener.z,listener.z-box.maxZ),0);
            double distance = Math.sqrt(dx*dx+dy*dy+dz*dz)/zone.range();
            double fade = Math.clamp(distance,0,1);
            fade = 1-fade*fade*(3-2*fade);
            loudest = Math.max(loudest,(float)(zone.volume()*fade));
        }
        return loudest;
    }
}
