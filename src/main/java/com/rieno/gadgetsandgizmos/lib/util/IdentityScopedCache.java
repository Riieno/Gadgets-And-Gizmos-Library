package com.rieno.gadgetsandgizmos.lib.util;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

// Cache derived scopes on the owning thread without hashing a mutable source document
public final class IdentityScopedCache<S, K, D, V>{
    private final Map<S, Map<K, Entry<D, V>>> sources = new IdentityHashMap<>();
    private final int maximumEntries;
    private int size;

    public IdentityScopedCache(int maximumEntries){ this.maximumEntries = Math.max(1, maximumEntries); }

    public V get(S source, K scope, D dependencies, Supplier<? extends V> loader){
        Map<K, Entry<D, V>> scopes = sources.get(source);
        Entry<D, V> previous = scopes == null ? null : scopes.get(scope);
        if(previous != null && Objects.equals(previous.dependencies(), dependencies)) return previous.value();
        V value = Objects.requireNonNull(loader).get();
        if(previous == null && size >= maximumEntries){ clear(); scopes = null; }
        if(scopes == null){ scopes = new HashMap<>(); sources.put(source, scopes); }
        if(scopes.put(scope, new Entry<>(dependencies, value)) == null) size++;
        return value;
    }

    public void invalidate(S source){
        var removed = sources.remove(source);
        if(removed != null) size -= removed.size();
    }

    public void clear(){ sources.clear(); size = 0; }

    private record Entry<D, V>(D dependencies, V value){}
}
