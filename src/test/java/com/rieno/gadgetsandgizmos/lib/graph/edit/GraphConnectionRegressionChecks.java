package com.rieno.gadgetsandgizmos.lib.graph.edit;

import com.rieno.gadgetsandgizmos.lib.graph.GraphModel;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

// Bound dynamic-port validation work without a Minecraft client or frame-rate timing assumptions.
public final class GraphConnectionRegressionChecks{
    private static final AtomicInteger endpointReads = new AtomicInteger();
    private record Node(String id, String type, Set<String> inputs, Set<String> outputs) implements GraphModel.Node{}
    private record Edge(String id, String fromNode, String fromPort, String toNode, String toPort) implements GraphModel.Edge{
        @Override public String fromNode(){ endpointReads.incrementAndGet(); return fromNode; }
        @Override public String toNode(){ endpointReads.incrementAndGet(); return toNode; }
    }
    private GraphConnectionRegressionChecks(){}

    public static void main(String[] args){
        unrelatedGraph();
        selectedSchemas();
        indexedLargeGraph();
        changedSchema();
        independentScopes();
        System.out.println("All five graph connection regression checks passed.");
    }

    private static Node node(String id, boolean selected){ return new Node(id, selected ? "script" : "ordinary", Set.of("in"), Set.of("out")); }
    private static Edge edge(String id, String from, String output, String to, String input){ return new Edge(id, from, output, to, input); }
    private static int prune(List<Node> nodes, List<Edge> edges){
        return GraphConnections.prunePorts(nodes, edges, node -> node.type().equals("script"), Node::inputs, Node::outputs);
    }

    private static void unrelatedGraph(){
        List<Node> nodes = new ArrayList<>();
        List<Edge> edges = new ArrayList<>();
        for(int idx = 0; idx < 10_000; idx++) nodes.add(node("node" + idx, false));
        for(int idx = 0; idx < 20_000; idx++) edges.add(edge("wire" + idx, "node" + idx % 10_000, "out", "node" + (idx + 1) % 10_000, "in"));
        AtomicInteger visited = new AtomicInteger();
        endpointReads.set(0);
        int removed = GraphConnections.prunePorts(nodes, edges, node -> { visited.incrementAndGet(); return false; },
                node -> { throw new AssertionError("Unrelated input schema was evaluated"); },
                node -> { throw new AssertionError("Unrelated output schema was evaluated"); });
        require(removed == 0 && visited.get() == nodes.size() && endpointReads.get() == 0 && edges.size() == 20_000,
                "A graph without scripts still inspected wires");
        System.out.println("PASS: 10,000 ordinary nodes and 20,000 wires require zero wire lookups or schema reads");
    }

    private static void selectedSchemas(){
        var nodes = List.of(node("script", true), node("ordinary", false));
        var edges = new ArrayList<>(List.of(
                edge("valid-in", "ordinary", "out", "script", "in"),
                edge("bad-in", "ordinary", "out", "script", "removed"),
                edge("valid-out", "script", "out", "ordinary", "in"),
                edge("bad-out", "script", "removed", "ordinary", "in"),
                edge("unrelated", "ordinary", "unknown", "missing", "unknown"),
                edge("self", "script", "out", "script", "in"),
                edge("fan-in", "ordinary", "out", "script", "in")));
        Edge retained = edges.getFirst();
        require(prune(nodes, edges) == 2, "Invalid script input/output wires were not pruned");
        require(edges.stream().map(Edge::id).toList().equals(List.of("valid-in", "valid-out", "unrelated", "self", "fan-in"))
                && edges.getFirst() == retained, "Port pruning changed wire order, identity, unrelated wires or fan-in");
        System.out.println("PASS: Only removed dynamic ports lose wires; order, identities and permitted fan-in remain intact");
    }

    private static void indexedLargeGraph(){
        List<Node> nodes = new ArrayList<>();
        nodes.add(node("source", true)); nodes.add(node("target", true));
        for(int idx = 0; idx < 10_000; idx++) nodes.add(node("ordinary" + idx, false));
        List<Edge> edges = new ArrayList<>();
        for(int idx = 0; idx < 20_000; idx++) edges.add(edge("wire" + idx, "source", "out", "target", "in"));
        AtomicInteger selections = new AtomicInteger(), inputs = new AtomicInteger(), outputs = new AtomicInteger();
        endpointReads.set(0);
        long start = System.nanoTime();
        for(int tick = 0; tick < 20; tick++){
            int removed = GraphConnections.prunePorts(nodes, edges,
                    node -> { selections.incrementAndGet(); return node.type().equals("script"); },
                    node -> { inputs.incrementAndGet(); return node.inputs(); },
                    node -> { outputs.incrementAndGet(); return node.outputs(); });
            require(removed == 0, "Valid large graph lost wires");
        }
        require(selections.get() == nodes.size() * 20 && endpointReads.get() == edges.size() * 40
                && inputs.get() == 20 && outputs.get() == 20, "Graph validation repeated node scans or schema evaluation per wire");
        System.out.println("PASS: 20 passes over 10,002 nodes / 20,000 wires use one input/output schema each per pass ("
                + (System.nanoTime() - start) / 1_000_000 + " ms total)");
    }

    private static void changedSchema(){
        var edges = new ArrayList<>(List.of(edge("retained", "source", "out", "target", "in"),
                edge("removed", "source", "out", "target", "old")));
        Node source = node("source", true);
        require(prune(List.of(source, new Node("target", "script", Set.of("in", "old"), Set.of("out"))), edges) == 0, "Initial schema lost valid wires");
        require(prune(List.of(source, node("target", true)), edges) == 1 && edges.getFirst().id().equals("retained"), "Schema edit retained a stale port cache");
        require(prune(List.of(source, node("target", true)), edges) == 0, "Unchanged schema repeated a destructive edit");
        System.out.println("PASS: Port edits are validated immediately and repeated checks preserve valid wires");
    }

    private static void independentScopes(){
        var main = new ArrayList<>(List.of(edge("main", "script", "out", "script", "in")));
        var function = new ArrayList<>(List.of(edge("function", "script", "out", "script", "in")));
        require(prune(List.of(node("script", true)), main) == 0, "Main graph lost a valid wire");
        require(prune(List.of(new Node("script", "script", Set.of("different"), Set.of("out"))), function) == 1
                && main.size() == 1, "Function validation leaked across graph scopes with the same node ID");
        System.out.println("PASS: Main and function graphs resolve shared node IDs independently");
    }

    private static void require(boolean condition, String message){ if(!condition) throw new AssertionError(message); }
}
