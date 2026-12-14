package com.rieno.gadgetsandgizmos.lib.inventory;

import java.util.*;
import java.util.function.Function;

// Overlapping explicit groups share their selected storage without joining unrelated group members.
public final class StorageNetworkIndex{
    private StorageNetworkIndex(){}
    public static <K, T> Map<K, List<T>> build(Collection<StorageNetworkGroups.Partition<T>> networks, Function<T, K> key){
        Map<K, LinkedHashMap<K, T>> ordinary = new LinkedHashMap<>();
        for(var network : networks){
            if(network.isolated()) continue;
            LinkedHashMap<K, T> merged = new LinkedHashMap<>();
            for(T value : network.members()){
                K id = key.apply(value); merged.putIfAbsent(id, value);
                merged.putAll(ordinary.getOrDefault(id, new LinkedHashMap<>()));
            }
            for(K id : merged.keySet()) ordinary.put(id, merged);
        }
        Map<K, LinkedHashMap<K, T>> result = new LinkedHashMap<>();
        ordinary.forEach((id, values) -> result.put(id, new LinkedHashMap<>(values)));
        for(var network : networks){
            if(!network.isolated()) continue;
            for(T value : network.members()){
                var members = result.computeIfAbsent(key.apply(value), ignored -> new LinkedHashMap<>());
                for(T member : network.members()) members.putIfAbsent(key.apply(member), member);
            }
        }
        Map<K, List<T>> resolved = new LinkedHashMap<>(); result.forEach((id, values) -> resolved.put(id, List.copyOf(values.values())));
        return resolved;
    }
}
