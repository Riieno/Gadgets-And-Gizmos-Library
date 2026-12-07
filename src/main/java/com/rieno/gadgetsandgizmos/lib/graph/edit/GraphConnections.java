package com.rieno.gadgetsandgizmos.lib.graph.edit;

import com.rieno.gadgetsandgizmos.lib.graph.GraphModel;
import java.util.*;
import java.util.function.BiPredicate;

/** Normalize server-ordered connection edits while preserving explicitly permitted input fan-in. */
public final class GraphConnections{
    private record Input(String node, String port){}
    private GraphConnections(){}
    public static <N extends GraphModel.Node, E extends GraphModel.Edge> void prune(Collection<N> nodes, List<E> edges, BiPredicate<N, String> allowFanIn){
        Map<String, N> byId = new HashMap<>(); nodes.forEach(node -> byId.put(node.id(), node));
        edges.removeIf(edge -> !byId.containsKey(edge.fromNode()) || !byId.containsKey(edge.toNode()));
        Map<Input, E> latest = new HashMap<>();
        for(var edge : edges) if(!allowFanIn.test(byId.get(edge.toNode()), edge.toPort())) latest.put(new Input(edge.toNode(), edge.toPort()), edge);
        edges.removeIf(edge -> {
            var retained = latest.get(new Input(edge.toNode(), edge.toPort()));
            return retained != null && retained != edge;
        });
    }
}
