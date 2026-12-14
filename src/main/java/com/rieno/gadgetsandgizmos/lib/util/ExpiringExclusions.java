package com.rieno.gadgetsandgizmos.lib.util;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;

// Bounded temporary exclusions whose expiry can invalidate an event-driven selection
public final class ExpiringExclusions<K>{
    private final Map<K, Long> expires = new HashMap<>();
    private final int limit;

    public ExpiringExclusions(int limit){
        if(limit < 1) throw new IllegalArgumentException("Positive exclusion limit required");
        this.limit = limit;
    }

    public void exclude(K key, long tick, long duration){
        expires.put(java.util.Objects.requireNonNull(key), tick + Math.max(1, duration));
        while(expires.size() > limit) expires.remove(expires.entrySet().stream().min(Comparator.comparingLong(Map.Entry::getValue)).orElseThrow().getKey());
    }

    public boolean expire(long tick){ return expires.entrySet().removeIf(entry -> tick < 0 || entry.getValue() <= tick); }
    public boolean contains(K key){ return expires.containsKey(key); }
    public void remove(K key){ expires.remove(key); }
    public void clear(){ expires.clear(); }
}
