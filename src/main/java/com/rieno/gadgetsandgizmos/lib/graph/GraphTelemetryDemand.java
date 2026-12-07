package com.rieno.gadgetsandgizmos.lib.graph;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Compile the union of visible consumers without making an unrelated display observe every graph port. */
public final class GraphTelemetryDemand<K>{
    private final Map<Object, Set<K>> readers = new HashMap<>();
    private Set<K> requested = Set.of();
    private long revision;

    public void subscribe(Object reader, Collection<K> ports){
        Set<K> next = Set.copyOf(ports);
        if(next.equals(readers.put(reader, next))) return;
        rebuild();
    }

    public void unsubscribe(Object reader){ if(readers.remove(reader) != null) rebuild(); }
    public boolean requested(K port){ return requested.contains(port); }
    public Set<K> ports(){ return requested; }
    public long revision(){ return revision; }
    public void clear(){ readers.clear(); if(!requested.isEmpty()){ requested = Set.of(); revision++; } }

    private void rebuild(){
        Set<K> next = new HashSet<>();
        readers.values().forEach(next::addAll);
        if(!requested.equals(next)){ requested = Set.copyOf(next); revision++; }
    }
}
