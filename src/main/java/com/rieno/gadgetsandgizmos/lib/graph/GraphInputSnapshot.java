package com.rieno.gadgetsandgizmos.lib.graph;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Function;

/** Converts changed input values only and retains the immutable snapshot while inputs are unchanged. */
public final class GraphInputSnapshot<K, V, R>{
    private Map<K, V> previous = new HashMap<>();
    private final Function<V, V> snapshotValue;
    private Map<K, R> snapshot = Map.of();

    public GraphInputSnapshot(){ this(Function.identity()); }
    public GraphInputSnapshot(Function<V, V> snapshotValue){ this.snapshotValue = Objects.requireNonNull(snapshotValue); }

    public Map<K, R> refresh(Collection<K> keys, Function<K, V> read, BiFunction<K, V, R> convert){
        Map<K, R> changed = null;
        Map<K, V> nextValues = null;
        for(K key : keys){
            V value = read.apply(key);
            if(previous.containsKey(key) && Objects.equals(previous.get(key), value)) continue;
            if(changed == null){ changed = new LinkedHashMap<>(snapshot); nextValues = new HashMap<>(previous); }
            changed.put(key, convert.apply(key, value));
            nextValues.put(key, snapshotValue.apply(value));
        }
        if((nextValues == null ? previous : nextValues).size() != keys.size()){
            if(changed == null){ changed = new LinkedHashMap<>(snapshot); nextValues = new HashMap<>(previous); }
            nextValues.keySet().retainAll(keys);
            changed.keySet().retainAll(keys);
        }
        if(changed != null){
            Map<K, R> next = Map.copyOf(changed);
            previous = nextValues;
            snapshot = next;
        }
        return snapshot;
    }

    public void clear(){ previous.clear(); snapshot = Map.of(); }
}
