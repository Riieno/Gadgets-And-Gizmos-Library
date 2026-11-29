package com.rieno.gadgetsandgizmos.lib.virtualkinetics;

import com.rieno.gadgetsandgizmos.lib.kinetics.KineticGraphHelper;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.Set;

// Find the blocks hosting virtual kinetics anywhere in the connected kinetic graph of some starting members
public final class VirtualKineticGraph{
    private VirtualKineticGraph(){}

    public static Set<KineticBlockEntity> connectedHosts(Collection<? extends KineticBlockEntity> starts, int limit){
        Set<KineticBlockEntity> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<KineticBlockEntity> hosts = new LinkedHashSet<>();
        ArrayDeque<KineticBlockEntity> queue = new ArrayDeque<>();
        for(var start : starts){
            if(start != null && visited.add(start)) queue.add(start);
        }
        while(!queue.isEmpty() && visited.size() <= limit){
            var current = queue.removeFirst();
            if(current instanceof VirtualKineticBlockEntity virtual && virtual.ct$getVirtualKineticParent() != null){
                hosts.add(virtual.ct$getVirtualKineticParent());
            }
            for(var next : KineticGraphHelper.getConnectedNeighbours(current)){
                if(next != null && !next.isRemoved() && visited.add(next)) queue.add(next);
            }
        }
        return hosts;
    }
}
