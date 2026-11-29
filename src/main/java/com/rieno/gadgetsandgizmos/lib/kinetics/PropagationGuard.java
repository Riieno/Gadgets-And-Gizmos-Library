package com.rieno.gadgetsandgizmos.lib.kinetics;

import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

// Stop a recursive propagation branch from revisiting an unchanged node state
public final class PropagationGuard<N, S>{
    // Each owning thread retains only the states on its current call stack
    private final ThreadLocal<Map<N, Set<S>>> active = ThreadLocal.withInitial(IdentityHashMap::new);

    // Allow changed states and independent branches while stopping a repeated cycle
    public boolean run(N node, S state, Runnable action){
        Map<N, Set<S>> nodes = active.get();
        Set<S> states = nodes.computeIfAbsent(node, ignored -> new HashSet<>());
        if(!states.add(state)) return false;
        try{
            action.run();
            return true;
        }finally{
            states.remove(state);
            if(states.isEmpty()) nodes.remove(node);
            if(nodes.isEmpty()) active.remove();
        }
    }
}
