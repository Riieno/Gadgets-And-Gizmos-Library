package com.rieno.gadgetsandgizmos.lib.graph.edit;

import com.rieno.gadgetsandgizmos.lib.graph.GraphModel;
import java.util.*;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;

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

    // Validate only selected nodes' schemas, resolving endpoints once and each connected schema at most once.
    public static <N extends GraphModel.Node, E extends GraphModel.Edge> int prunePorts(Collection<N> nodes, List<E> edges,
            Predicate<N> selected, Function<N, ? extends Collection<String>> inputs, Function<N, ? extends Collection<String>> outputs){
        Map<String, N> byId = new HashMap<>();
        for(N node : nodes) if(selected.test(node)) byId.putIfAbsent(node.id(), node);
        if(byId.isEmpty() || edges.isEmpty()) return 0;
        Map<String, Set<String>> inputPorts = new HashMap<>(), outputPorts = new HashMap<>();
        int previous = edges.size();
        edges.removeIf(edge -> {
            N source = byId.get(edge.fromNode()), target = byId.get(edge.toNode());
            return source != null && !outputPorts.computeIfAbsent(source.id(), id -> Set.copyOf(outputs.apply(source))).contains(edge.fromPort())
                    || target != null && !inputPorts.computeIfAbsent(target.id(), id -> Set.copyOf(inputs.apply(target))).contains(edge.toPort());
        });
        return previous - edges.size();
    }
}
