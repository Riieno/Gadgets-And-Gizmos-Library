package com.rieno.gadgetsandgizmos.lib.util;

import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.Objects;
import java.util.function.Function;

// Convert borrowed values only when the consumer reads a changed key
public final class MappedValueView<K, V, R> extends AbstractMap<K, R>{
    private final Map<K, V> source;
    private final Function<V, R> convert;

    public MappedValueView(Map<K, V> source, Function<V, R> convert){
        this.source = Objects.requireNonNull(source);
        this.convert = Objects.requireNonNull(convert);
    }

    @Override public R get(Object key){
        V val = source.get(key);
        return val == null ? null : convert.apply(val);
    }
    @Override public int size(){ return source.size(); }
    @Override public Set<Entry<K, R>> entrySet(){
        return new AbstractSet<>(){
            @Override public int size(){ return source.size(); }
            @Override public Iterator<Entry<K, R>> iterator(){
                Iterator<Entry<K, V>> entries = source.entrySet().iterator();
                return new Iterator<>(){
                    @Override public boolean hasNext(){ return entries.hasNext(); }
                    @Override public Entry<K, R> next(){
                        Entry<K, V> entry = entries.next();
                        return new SimpleImmutableEntry<>(entry.getKey(), convert.apply(entry.getValue()));
                    }
                };
            }
        };
    }
}
