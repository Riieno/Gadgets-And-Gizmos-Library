package com.rieno.gadgetsandgizmos.lib.graph;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

public final class GraphHeldBindings<P>{
    private final Map<P, Set<String>> held = new WeakHashMap<>();

    public boolean update(P player, String binding, boolean pressed){
        if(player == null || binding == null || binding.isBlank()) return false;
        if(pressed){
            boolean first = !held(binding);
            return held.computeIfAbsent(player, ignored -> new HashSet<>()).add(binding) && first;
        }
        var keys = held.get(player);
        if(keys == null || !keys.remove(binding)) return false;
        if(keys.isEmpty()) held.remove(player);
        return !held(binding);
    }

    public Set<String> release(P player){
        var keys = held.remove(player);
        if(keys == null) return Set.of();
        keys.removeIf(this::held);
        return keys;
    }

    public boolean isEmpty(){ return held.isEmpty(); }
    public void clear(){ held.clear(); }

    private boolean held(String binding){
        for(var keys : held.values()) if(keys.contains(binding)) return true;
        return false;
    }
}
