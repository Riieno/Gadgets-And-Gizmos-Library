package com.rieno.gadgetsandgizmos.lib.create;

import com.simibubi.create.content.kinetics.fan.AirCurrent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// Refresh raw client airflow geometry for consumers which perform their own visual occlusion
public final class AirCurrentVisuals{
    private AirCurrentVisuals(){}

    // Server processing and ordinary fan particles continue to use AirCurrent.rebuild
    public static boolean refresh(AirCurrent current){
        if(current == null || current.source.getAirCurrentWorld() == null
                || !current.source.getAirCurrentWorld().isClientSide) return false;
        var source = current.source;
        current.direction = source.getAirflowOriginSide();
        current.pushing = source.getAirFlowDirection() == current.direction;
        float distance = source.getSpeed() == 0 ? 0 : source.getMaxDistance();
        current.maxDistance = Float.isFinite(distance) ? Math.max(0, distance) : 0;
        current.segments.clear();
        current.bounds = new AABB(source.getAirCurrentPos());
        if(current.direction != null && current.maxDistance > 0)
            current.bounds = current.bounds.expandTowards(Vec3.atLowerCornerOf(current.direction.getNormal()).scale(current.maxDistance));
        return true;
    }
}
