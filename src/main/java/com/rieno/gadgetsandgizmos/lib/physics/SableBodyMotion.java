package com.rieno.gadgetsandgizmos.lib.physics;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.world.phys.Vec3;
import java.util.Map;
import java.util.WeakHashMap;

// Track pose displacement as well as physics velocity so external tools remain visible to avoidance
public final class SableBodyMotion{
    private static final ThreadLocal<Map<SubLevel, Sample>> SAMPLES = ThreadLocal.withInitial(WeakHashMap::new);
    private SableBodyMotion(){}

    public static Vec3 velocity(SubLevel body){
        var position = body.logicalPose().position();
        Vec3 point = new Vec3(position.x(), position.y(), position.z());
        Vec3 nativeVelocity = body instanceof ServerSubLevel server
                ? new Vec3(server.latestLinearVelocity.x, server.latestLinearVelocity.y, server.latestLinearVelocity.z) : Vec3.ZERO;
        long tick = body.getLevel().getGameTime();
        Sample sample = SAMPLES.get().computeIfAbsent(body, ignored -> new Sample(tick, point));
        if(tick < sample.tick || tick - sample.tick > 20){ sample.tick = tick; sample.point = point; sample.previous = point; sample.previousTick = tick; }
        if(tick != sample.tick){
            sample.previous = sample.point; sample.previousTick = sample.tick;
            sample.tick = tick;
        }
        sample.point = point;
        double seconds = Math.max(1, tick - sample.previousTick) / 20.0D;
        Vec3 observed = point.subtract(sample.previous).scale(1.0D / seconds);
        return observed.lengthSqr() > nativeVelocity.lengthSqr() ? observed : nativeVelocity;
    }

    private static final class Sample{
        private long tick, previousTick;
        private Vec3 point, previous;
        private Sample(long tick, Vec3 point){ this.tick = tick; previousTick = tick; this.point = point; previous = point; }
    }
}
