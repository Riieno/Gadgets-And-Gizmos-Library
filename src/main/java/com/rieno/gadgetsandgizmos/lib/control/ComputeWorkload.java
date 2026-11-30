package com.rieno.gadgetsandgizmos.lib.control;

import java.util.Map;
import java.util.WeakHashMap;

// Include live editor demands without counting multiple views of the same controller twice
public final class ComputeWorkload{
    private final Map<Object, Entry> previews = new WeakHashMap<>();
    public record Sample(int nodes, int wires, int storageNodes, long cpuNanos){
        public Sample max(Sample other){
            return new Sample(Math.max(nodes, other.nodes), Math.max(wires, other.wires),
                    Math.max(storageNodes, other.storageNodes), Math.max(cpuNanos, other.cpuNanos));
        }
    }
    public void publish(Object owner, long tick, Sample sample){ previews.put(owner, new Entry(tick, sample)); }
    public void remove(Object owner){ previews.remove(owner); }
    public void clear(){ previews.clear(); }
    public Sample combined(long tick, Sample applied){
        previews.values().removeIf(entry -> tick < entry.tick || tick - entry.tick > 40);
        for(var entry : previews.values()) applied = applied.max(entry.sample);
        return applied;
    }
    private record Entry(long tick, Sample sample){}
}
