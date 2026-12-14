package com.rieno.gadgetsandgizmos.lib.scm;

import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.Map;

// Keep travel to a docking entry separate from the direct connector capture
public final class ScmDockingNavigation{
    public static final double ENTRY_TOLERANCE = 0.25D;
    public static final double CAPTURE_TOLERANCE = 0.18D;
    public static final double CAPTURE_SPEED = 1.0D;

    private ScmDockingNavigation(){}

    // All callers use live percentages for travel and physical speeds for connector capture
    public static Map<String, Double> movementParameters(Vec3 target, Vec3 facing, Vec3 up, boolean align,
                                                         boolean capture, double percentage, double physicalSpeed, double tolerance){
        Map<String, Double> values = new LinkedHashMap<>(targetParameters(target, facing, up, align));
        values.put("speed", capture ? Math.max(0, Math.min(CAPTURE_SPEED, physicalSpeed)) : percentage);
        values.put("drive_throttle", percentage);
        values.put("tolerance", capture ? CAPTURE_TOLERANCE : tolerance);
        values.put("avoid_collisions", capture ? 0.0D : 1.0D);
        if(!capture) values.put("speed_fraction", 1.0D);
        return Map.copyOf(values);
    }

    public static Map<String, Double> cruiseParameters(Map<String, Double> parameters, double percentage){
        Map<String, Double> values = new LinkedHashMap<>(parameters);
        values.put("speed", percentage);
        values.put("speed_fraction", 1.0D);
        values.put("drive_throttle", percentage);
        return Map.copyOf(values);
    }

    // Start connector alignment before a low berth requires the hull's final footprint
    public static boolean alignAtEntry(Vec3 position, Vec3 entry, double hullSpan){
        double distance = Math.clamp(Double.isFinite(hullSpan) ? hullSpan * 2 : 8, 8, 64);
        return position.distanceToSqr(entry) <= distance * distance;
    }

    // Request ordinary navigation until capture explicitly takes connector alignment
    public static Map<String, Double> targetParameters(Vec3 target, Vec3 facing, Vec3 up, boolean capture){
        Map<String, Double> values = new LinkedHashMap<>();
        values.put("x", target.x);
        values.put("y", target.y);
        values.put("z", target.z);
        if(capture){
            values.put("target_direction_x", -facing.x);
            values.put("target_direction_y", -facing.y);
            values.put("target_direction_z", -facing.z);
            values.put("target_up_x", up.x);
            values.put("target_up_y", up.y);
            values.put("target_up_z", up.z);
        }
        return Map.copyOf(values);
    }

    // A planned transit endpoint hands off to live connector navigation even outside its capture corridor
    public static boolean entryTransitReached(boolean commandComplete, boolean entryOverlaps){
        return commandComplete || entryOverlaps;
    }
}
