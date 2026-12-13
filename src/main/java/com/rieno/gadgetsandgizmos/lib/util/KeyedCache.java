package com.rieno.gadgetsandgizmos.lib.util;

import java.util.Objects;
import java.util.function.Supplier;

// Retain a result on its owning thread until an immutable dependency key changes
public final class KeyedCache<K, V>{
    private K key;
    private V value;
    private boolean present;

    public V get(K key, Supplier<? extends V> loader){
        if(present && Objects.equals(this.key, key)) return value;
        V next = Objects.requireNonNull(loader).get();
        this.key = key;
        value = next;
        present = true;
        return next;
    }

    public void invalidate(){ key = null; value = null; present = false; }
}
