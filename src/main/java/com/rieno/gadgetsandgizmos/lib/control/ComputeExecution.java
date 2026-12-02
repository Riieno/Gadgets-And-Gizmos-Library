package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.server.MinecraftServer;
import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;

// Keep executed CPU work separate from hardware reservations retained by blocked consumers
public final class ComputeExecution{
    private static final Map<Object, Sample> SAMPLES = new WeakHashMap<>();
    private ComputeExecution(){}

    // Add deterministic work only after it executes; multiple runtimes on one controller share the tick
    public static void record(MinecraftServer server, Object consumer, long cpuNanos){
        record(server, server.getTickCount(), consumer, cpuNanos);
    }
    static synchronized void record(Object scope, int tick, Object consumer, long cpuNanos){
        if(cpuNanos < 0) throw new IllegalArgumentException("Executed CPU work cannot be negative");
        var prev = SAMPLES.get(consumer);
        long load = prev != null && prev.scope.get() == scope && prev.tick == tick ? prev.cpuNanos : 0;
        SAMPLES.put(consumer, new Sample(new WeakReference<>(scope), tick, SimulatedComputeProfiler.add(load, cpuNanos)));
    }
    static synchronized long load(Object scope, int tick, Object consumer){
        var sample = SAMPLES.get(consumer);
        // Cluster thermals run before controllers and therefore consume the preceding server tick
        if(sample == null || sample.scope.get() != scope || tick < sample.tick || tick - sample.tick > 1) return 0;
        return sample.cpuNanos;
    }
    static synchronized void remove(Object consumer){ SAMPLES.remove(consumer); }
    private record Sample(WeakReference<Object> scope, int tick, long cpuNanos){}
}
