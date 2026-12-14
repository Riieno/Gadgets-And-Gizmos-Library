package com.rieno.gadgetsandgizmos.lib.navigation;

import net.minecraft.world.phys.Vec3;

// Retain a manoeuvre while it makes measurable progress, regardless of vessel size or speed
public record ManeuverProgress(long tick, double remaining){
    public static double remaining(Vec3 position, java.util.List<Vec3> points){
        double distance = 0;
        Vec3 previous = position;
        for(Vec3 point : points){ distance += previous.distanceTo(point); previous = point; }
        return distance;
    }

    public ManeuverProgress advance(long now, double distance){
        return now < tick || distance < remaining - 0.25D ? new ManeuverProgress(now, distance) : this;
    }

    public boolean stalled(long now, long timeout){ return now < tick || now - tick > timeout; }
}
