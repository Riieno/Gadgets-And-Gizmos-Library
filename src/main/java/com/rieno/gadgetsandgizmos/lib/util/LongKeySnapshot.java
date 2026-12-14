package com.rieno.gadgetsandgizmos.lib.util;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import java.util.AbstractMap;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

// Immutable snapshots with mixed long hashes, including packed coordinates with identical Long.hashCode values
public final class LongKeySnapshot<V> extends AbstractMap<Long, V>{
    private final Map<Long, V> values;

    private LongKeySnapshot(Map<Long, ? extends V> source){
        var copy = new Long2ObjectOpenHashMap<V>(source.size());
        source.forEach((key, value) -> copy.put(Objects.requireNonNull(key).longValue(), Objects.requireNonNull(value)));
        values = Collections.unmodifiableMap(copy);
    }

    @SuppressWarnings("unchecked")
    public static <V> Map<Long, V> copyOf(Map<Long, ? extends V> source){
        if(source instanceof LongKeySnapshot<?>) return (Map<Long, V>)source;
        return new LongKeySnapshot<>(source);
    }

    @Override public V get(Object key){ return values.get(key); }
    @Override public boolean containsKey(Object key){ return values.containsKey(key); }
    @Override public int size(){ return values.size(); }
    @Override public Set<Entry<Long, V>> entrySet(){ return values.entrySet(); }
}
