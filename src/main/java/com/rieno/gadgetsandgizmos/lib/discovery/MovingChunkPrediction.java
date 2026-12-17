package com.rieno.gadgetsandgizmos.lib.discovery;

import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class MovingChunkPrediction{
    static final int MAX_CHUNKS = 256;
    static final double IMMINENT_SECONDS = 0.5D;
    private static final double MAX_DISTANCE = 640.0D;
    private static final double SEGMENT_LENGTH = 48.0D;
    private static final int MAX_PROBES = 4096;

    private final Map<UUID, Sample> previous = new HashMap<>();

    private record Sample(Vec3 velocity, long tick){}
    record Target(ChunkPos pos, double seconds, boolean priority){
        boolean imminent(){ return seconds <= IMMINENT_SECONDS; }
    }

    private static final Comparator<Target> ORDER = Comparator
            .comparing((Target target) -> !target.imminent())
            .thenComparingDouble(target -> target.seconds() - (target.priority() ? 0.25D : 0.0D));

    List<Target> predict(Collection<MovingChunkResidency.TrackedRegion> regions, long tick, double lead){
        Map<ChunkPos, Target> targets = new LinkedHashMap<>();
        int probes = 0;
        for(var tracked : regions){
            if(tracked == null || tracked.region() == null) continue;
            AABB bounds = tracked.region().bounds();
            Vec3 velocity = tracked.region().velocity();
            if(bounds == null || velocity == null || !Double.isFinite(velocity.x) || !Double.isFinite(velocity.z)
                    || !(Math.abs(bounds.minX) <= 30_000_000 && Math.abs(bounds.maxX) <= 30_000_000
                    && Math.abs(bounds.minZ) <= 30_000_000 && Math.abs(bounds.maxZ) <= 30_000_000)) continue;
            double speed = Math.hypot(velocity.x, velocity.z);
            if(speed <= 0.05D || !Double.isFinite(speed)) continue;
            Vec3 acceleration = acceleration(tracked.id(), velocity, speed, tick);
            double duration = Math.min(lead, MAX_DISTANCE / speed);
            int steps = Math.max(1, (int)Math.ceil(Math.max(duration / IMMINENT_SECONDS,
                    speed * duration / SEGMENT_LENGTH)));
            double step = duration / steps;
            Vec3 offset = Vec3.ZERO;
            for(int idx = 0; idx < steps && probes < MAX_PROBES; idx++){
                double time = (idx + 1) * step;
                double trend = Math.min(time, IMMINENT_SECONDS);
                double correction = trend * (time - 0.5D * trend);
                Vec3 next = new Vec3(velocity.x * time + acceleration.x * correction, 0.0D,
                        velocity.z * time + acceleration.z * correction);
                if(next.horizontalDistance() > MAX_DISTANCE) next = next.normalize().scale(MAX_DISTANCE);
                int count = sweep(targets, bounds.move(offset), next.subtract(offset), idx * step, step,
                        tracked.priority(), MAX_PROBES - probes);
                if(count == 0) break;
                probes += count;
                offset = next;
            }
            if(probes >= MAX_PROBES) break;
        }
        previous.values().removeIf(sample -> sample.tick() != tick);
        List<Target> sorted = new ArrayList<>(targets.values());
        sorted.sort(ORDER);
        return List.copyOf(sorted.subList(0, Math.min(MAX_CHUNKS, sorted.size())));
    }

    private Vec3 acceleration(UUID id, Vec3 velocity, double speed, long tick){
        if(id == null) return Vec3.ZERO;
        Sample last = previous.put(id, new Sample(velocity, tick));
        if(last == null || tick <= last.tick() || tick - last.tick() > 6) return Vec3.ZERO;
        Vec3 delta = new Vec3(velocity.x - last.velocity().x, 0.0D, velocity.z - last.velocity().z);
        double magnitude = delta.horizontalDistance();
        if(!Double.isFinite(magnitude) || magnitude > speed) return Vec3.ZERO;
        return delta.scale(Math.min(20.0D / (tick - last.tick()), 0.5D * speed / Math.max(0.001D, magnitude)));
    }

    private static int sweep(Map<ChunkPos, Target> targets, AABB bounds, Vec3 delta, double start,
                             double duration, boolean priority, int remaining){
        double margin = priority ? 1.0D : 4.0D;
        int minX = Mth.floor(bounds.minX + Math.min(0.0D, delta.x) - margin) >> 4;
        int maxX = Mth.floor(bounds.maxX + Math.max(0.0D, delta.x) + margin) >> 4;
        int minZ = Mth.floor(bounds.minZ + Math.min(0.0D, delta.z) - margin) >> 4;
        int maxZ = Mth.floor(bounds.maxZ + Math.max(0.0D, delta.z) + margin) >> 4;
        long count = ((long)maxX - minX + 1L) * ((long)maxZ - minZ + 1L);
        if(count <= 0 || count > remaining) return 0;
        for(int chunkX = minX; chunkX <= maxX; chunkX++){
            for(int chunkZ = minZ; chunkZ <= maxZ; chunkZ++){
                double nearX = chunkX * 16.0D - bounds.maxX - margin;
                double farX = (chunkX + 1) * 16.0D - bounds.minX + margin;
                double nearZ = chunkZ * 16.0D - bounds.maxZ - margin;
                double farZ = (chunkZ + 1) * 16.0D - bounds.minZ + margin;
                double enterX = delta.x == 0 ? 0 : Math.min(nearX / delta.x, farX / delta.x);
                double leaveX = delta.x == 0 ? Double.POSITIVE_INFINITY : Math.max(nearX / delta.x, farX / delta.x);
                double enterZ = delta.z == 0 ? 0 : Math.min(nearZ / delta.z, farZ / delta.z);
                double leaveZ = delta.z == 0 ? Double.POSITIVE_INFINITY : Math.max(nearZ / delta.z, farZ / delta.z);
                double enter = Math.max(0, Math.max(enterX, enterZ));
                if(enter > 1.0D || enter + 1.0E-9D >= Math.min(leaveX, leaveZ)) continue;
                ChunkPos pos = new ChunkPos(chunkX, chunkZ);
                Target target = new Target(pos, start + enter * duration, priority);
                Target prev = targets.get(pos);
                if(prev == null || ORDER.compare(target, prev) < 0) targets.put(pos, target);
            }
        }
        return (int)count;
    }
}
