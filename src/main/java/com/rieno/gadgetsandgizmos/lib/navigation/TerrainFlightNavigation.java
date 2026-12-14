package com.rieno.gadgetsandgizmos.lib.navigation;

import com.rieno.gadgetsandgizmos.lib.hologram.WorldSurvey;
import com.rieno.gadgetsandgizmos.lib.scm.ScmSpeedControl;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.function.ToDoubleFunction;

// Plan a reachable altitude and speed from immutable terrain and measured flight authority
public final class TerrainFlightNavigation{
    private TerrainFlightNavigation(){}

    public record Motion(Vec3 velocity, double speed, double climbAcceleration,
                         double verticalBrakingAcceleration, double brakingAcceleration){
        public Motion{
            velocity = velocity == null ? Vec3.ZERO : velocity;
            speed = positive(speed);
            climbAcceleration = positive(climbAcceleration);
            verticalBrakingAcceleration = positive(verticalBrakingAcceleration);
            brakingAcceleration = positive(brakingAcceleration);
        }
    }

    public record Guidance(Vec3 target, double speedLimit, double lookahead, boolean complete, boolean terrainFollowing){}

    // Include the time needed to arrest descent, gain clearance and brake forward travel
    public static double lookahead(Motion motion, double clearance){
        double speed = Math.max(motion.speed(), Math.hypot(motion.velocity().x, motion.velocity().z));
        double climb = climbSeconds(Math.max(4, positive(clearance)), motion);
        double braking = speed * speed / (2 * Math.max(0.05D, motion.brakingAcceleration()));
        return Math.clamp(speed * (2 + Math.min(12, climb)) + braking, 32, 192);
    }

    // Leave room for the complete footprint and chunk-centre rounding within the survey
    public static int surveyWidth(Motion motion, double clearance, List<AABB> hull){
        double radius = 0;
        for(AABB box : hull) radius = Math.max(radius, Math.max(Math.max(Math.abs(box.minX), Math.abs(box.maxX)),
                Math.max(Math.abs(box.minZ), Math.abs(box.maxZ))));
        int half = (int)Math.ceil((lookahead(motion, clearance) + radius + 16) / 16);
        return Math.min(31, Math.max(9, half * 2 + 1));
    }

    public static Guidance plan(WorldSurvey survey, Vec3 start, Vec3 destination, List<AABB> hull,
                                Motion motion, double clearance, double releaseDistance){
        return planWithHeights(survey == null ? null : survey::terrainHeight, start, destination, hull,
                motion, clearance, releaseDistance);
    }

    // Accept loaded height queries as well as immutable survey snapshots
    public static Guidance planWithHeights(ToDoubleFunction<AABB> heights, Vec3 start, Vec3 destination,
                                           List<AABB> hull, Motion motion, double clearance, double releaseDistance){
        double horizon = lookahead(motion, clearance);
        if(heights == null || hull == null || hull.isEmpty()) return new Guidance(start, 0, horizon, false, false);
        Vec3 horizontal = new Vec3(destination.x - start.x, 0, destination.z - start.z);
        double length = horizontal.length();
        if(length <= 1.0E-6D) return new Guidance(destination, motion.speed(), horizon, true, false);
        Vec3 direction = horizontal.scale(1 / length);
        double distance = Math.min(horizon, length);
        double travel = Math.min(distance, Math.max(8, Math.min(64, Math.max(motion.speed(),
                Math.hypot(motion.velocity().x, motion.velocity().z)))));
        double linearY = start.y + (destination.y - start.y) * travel / length;
        double altitude = linearY;
        double horizontalLimit = length > horizon ? Math.min(motion.speed(), ScmSpeedControl.stoppingSpeed(
                distance, 0.25D, 2, Math.max(0.05D, motion.brakingAcceleration()))) : motion.speed();
        boolean complete = true;
        boolean observed = false;
        boolean physicalClimb = false;
        for(double step = 0; ; step = Math.min(distance, step + 2)){
            Vec3 point = start.add(direction.scale(step));
            // Cruise clearance tapers to physical contact at the destination, rather than rejecting a supported berth
            double margin = positive(clearance) * Math.clamp((length - step) / Math.max(1, releaseDistance), 0, 1);
            double floor = Double.NEGATIVE_INFINITY;
            double physicalFloor = Double.NEGATIVE_INFINITY;
            for(AABB box : hull){
                double height = heights.applyAsDouble(box.move(point));
                if(!Double.isFinite(height)){ complete = false; break; }
                floor = Math.max(floor, height + margin - box.minY);
                physicalFloor = Math.max(physicalFloor, height + Math.min(0.25D, margin) - box.minY);
            }
            if(!complete){
                horizontalLimit = Math.min(horizontalLimit, ScmSpeedControl.stoppingSpeed(
                        Math.max(0, step - 2), 0.25D, 2, Math.max(0.05D, motion.brakingAcceleration())));
                break;
            }
            observed = true;
            altitude = Math.max(altitude, floor);
            // Preferred cruise height steers the climb; only actual terrain clearance limits forward speed
            double rise = physicalFloor - start.y;
            if(rise > 0.05D){
                physicalClimb = true;
                double seconds = climbSeconds(rise, motion);
                horizontalLimit = Math.min(horizontalLimit, approachSpeed(motion, step, Math.max(1, seconds + 1)));
            }
            if(step >= distance) break;
        }
        if(!observed) return new Guidance(start, 0, horizon, false, false);
        if(physicalClimb && (motion.climbAcceleration() <= 1.0E-8D || motion.verticalBrakingAcceleration() <= 1.0E-8D))
            return new Guidance(start, 0, horizon, complete, true);
        boolean vertical = physicalClimb && horizontalLimit < 0.5D;
        Vec3 target = vertical ? new Vec3(start.x, altitude, start.z)
                : new Vec3(start.x + direction.x * travel, altitude, start.z + direction.z * travel);
        double limit;
        if(vertical){
            limit = Math.min(motion.speed(), ScmSpeedControl.stoppingSpeed(altitude - start.y,
                    0.05D, 0.5D, Math.max(0.05D, motion.verticalBrakingAcceleration())));
        }else{
            double fraction = travel / Math.max(travel, target.distanceTo(start));
            limit = Math.min(motion.speed(), horizontalLimit / Math.max(1.0E-6D, fraction));
        }
        return new Guidance(target, limit, horizon, complete, physicalClimb || altitude > linearY + 0.25D);
    }

    private static double climbSeconds(double rise, Motion motion){
        if(motion.climbAcceleration() <= 1.0E-8D) return Double.POSITIVE_INFINITY;
        double rate = motion.velocity().y;
        double acceleration = motion.climbAcceleration();
        double climb = (Math.sqrt(rate * rate + 2 * acceleration * rise) - rate) / acceleration;
        return climb + Math.max(0, rate) / Math.max(0.05D, motion.verticalBrakingAcceleration());
    }

    // Include distance covered while slowing to the selected climb approach speed
    private static double approachSpeed(Motion motion, double distance, double seconds){
        double actual = Math.hypot(motion.velocity().x, motion.velocity().z);
        double available = Math.max(0, distance - actual * 0.35D);
        double low = 0, high = Math.min(motion.speed(), available / seconds);
        double braking = Math.max(0.05D, motion.brakingAcceleration());
        for(int idx = 0; idx < 24; idx++){
            double speed = (low + high) * 0.5D;
            double slowing = Math.min(seconds, Math.max(0, actual - speed) / braking);
            double travel = actual * slowing - braking * slowing * slowing * 0.5D + speed * (seconds - slowing);
            if(travel <= available) low = speed; else high = speed;
        }
        return low;
    }

    private static double positive(double value){ return Double.isFinite(value) ? Math.max(0, value) : 0; }
}
