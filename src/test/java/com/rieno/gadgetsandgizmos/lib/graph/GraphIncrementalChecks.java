package com.rieno.gadgetsandgizmos.lib.graph;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

public final class GraphIncrementalChecks{
    private static int checks;

    public static void main(String[] args){
        deltas(); lazy(); seeding(); contexts(); snapshots(); mutable(); failures();
        System.out.println("Graph incremental checks passed: " + checks + " assertions");
    }

    private static final class Graph{
        final Map<String, Integer> sources = new HashMap<>(Map.of("a", 2, "b", 3));
        final Map<String, Integer> calls = new HashMap<>();
        final Map<String, Function<Graph, Integer>> operations = new HashMap<>();
        String context = "one";
        Object frame = new Object();
        final GraphIncrementalCache<String, Integer> cache = new GraphIncrementalCache<>(() -> context);
        int read(String key){
            return cache.read(key, frame, operations::containsKey, name -> {
                calls.merge(name, 1, Integer::sum);
                return operations.containsKey(name) ? operations.get(name).apply(this) : sources.get(name);
            });
        }
        void next(){ frame = new Object(); }
        int calls(String key){ return calls.getOrDefault(key, 0); }
    }

    private static void deltas(){
        var graph = new Graph();
        graph.operations.put("sum", g -> g.read("a") + g.read("b"));
        graph.operations.put("bucket", g -> g.read("sum") / 10);
        graph.operations.put("result", g -> g.read("bucket") + 7);
        for(int idx = 0; idx < 1000; idx++){
            graph.next();
            check(graph.read("result") == 7, "Unchanged chains return their original result");
            check(graph.read("result") == 7, "Fan-out reuses one source sample per frame");
        }
        check(graph.calls("sum") == 1 && graph.calls("result") == 1, "Stable transforms calculate once across 1000 frames");
        check(graph.calls("a") == 1000, "External sources retain their sampling cadence");
        graph.sources.put("a", 4); graph.next(); graph.read("result");
        check(graph.calls("sum") == 2 && graph.calls("bucket") == 2 && graph.calls("result") == 1,
                "An unchanged intermediate result stops the delta before downstream calculations");
        graph.sources.put("a", 20); graph.next();
        check(graph.read("result") == 9 && graph.calls("result") == 2, "A real delta reaches consumers");
        graph.cache.clear(); graph.next(); graph.read("result");
        check(graph.calls("result") == 3, "Replacing a compiled program drops retained results");
    }

    private static void lazy(){
        var graph = new Graph();
        graph.operations.put("branch", g -> g.read("a") > 0 ? g.read("b") : -1);
        check(graph.read("branch") == 3, "The selected branch reads its data");
        graph.sources.put("a", -1); graph.next();
        check(graph.read("branch") == -1 && graph.calls("b") == 1,
                "A changed selector stops validation before sampling the old branch");
        graph.sources.put("b", 99); graph.next(); graph.read("branch");
        check(graph.calls("b") == 1 && graph.calls("branch") == 2, "Inactive branches are neither sampled nor calculated");
        graph.sources.put("a", 1); graph.next();
        check(graph.read("branch") == 99, "Reactivated branches observe their latest value");
    }

    private static void seeding(){
        var graph = new Graph();
        graph.operations.put("result", g -> g.read("a") * 2);
        check(graph.read("result") == 4, "Initial source is visible");
        graph.sources.put("a", 9); graph.cache.invalidate("a");
        check(graph.read("result") == 18, "State changes invalidate consumers inside the same frame");
        graph.cache.seed("a", graph.frame, 12);
        check(graph.read("result") == 24, "Event snapshots override already sampled sources");
        graph.operations.put("other", g -> { g.cache.seed("sibling", g.frame, g.read("a")); return 0; });
        graph.operations.put("sibling", g -> g.read("a"));
        graph.read("other"); check(graph.read("sibling") == 12, "Multi-output calculations seed sibling ports");
        graph.next(); graph.sources.put("a", 30);
        check(graph.read("sibling") == 30, "A seeded sibling acquires dependencies before it can be retained");
    }

    private static void contexts(){
        var graph = new Graph();
        graph.operations.put("result", g -> g.context.length());
        check(graph.read("result") == 3, "Initial context is visible");
        graph.context = "different";
        check(graph.read("result") == 9, "Changing player scope cannot reuse the previous player's results");
        graph.context = "one";
        check(graph.read("result") == 3, "Returning to an earlier scope starts fresh");
    }

    private static void snapshots(){
        var inputs = new HashMap<>(Map.of("a", 1, "b", 2));
        var snapshot = new GraphInputSnapshot<String, Integer, String>();
        int[] converted = {0};
        var first = snapshot.refresh(List.of("a", "b"), inputs::get, (key, value) -> { converted[0]++; return value.toString(); });
        for(int idx = 0; idx < 100; idx++) check(first == snapshot.refresh(List.of("a", "b"), inputs::get,
                (key, value) -> { throw new AssertionError("Unchanged inputs must not be converted"); }), "Stable Lua inputs reuse their immutable snapshot");
        inputs.put("a", 3);
        var next = snapshot.refresh(List.of("a", "b"), inputs::get, (key, value) -> { converted[0]++; return value.toString(); });
        check(converted[0] == 3 && next.get("a").equals("3") && first.get("a").equals("1"), "Only the changed port is converted and earlier requests remain immutable");
        var removed = snapshot.refresh(List.of("b"), inputs::get, (key, value) -> value.toString());
        check(!removed.containsKey("a"), "Removed script ports disappear from the next snapshot");
        snapshot.clear();
        check(snapshot.refresh(List.of("b"), inputs::get, (key, value) -> "new").get("b").equals("new"), "Schema changes discard conversion assumptions");
        var retry = new GraphInputSnapshot<String, Integer, String>();
        retry.refresh(List.of("a", "b"), inputs::get, (key, value) -> value.toString());
        inputs.put("a", 7); inputs.put("b", 8);
        try{
            retry.refresh(List.of("a", "b"), inputs::get, (key, value) -> {
                if(key.equals("b")) throw new IllegalArgumentException("expected");
                return value.toString();
            });
            throw new AssertionError("Expected conversion failure");
        }catch(IllegalArgumentException expected){}
        var recovered = retry.refresh(List.of("a", "b"), inputs::get, (key, value) -> value.toString());
        check(recovered.equals(Map.of("a", "7", "b", "8")), "A failed conversion cannot partially advance the retained input snapshot");
    }

    private static void mutable(){
        var source = new HashMap<>(Map.of("value", 1));
        var cache = new GraphIncrementalCache<String, Map<String, Integer>>(() -> null, Map::copyOf);
        int[] calls = {0};
        Object[] frame = {new Object()};
        @SuppressWarnings("unchecked") Function<String, Map<String, Integer>>[] calculate = new Function[1];
        calculate[0] = key -> key.equals("source") ? source : Map.of("value",
                cache.read("source", frame[0], name -> false, calculate[0]).get("value") * ++calls[0]);
        check(cache.read("result", frame[0], key -> key.equals("result"), calculate[0]).get("value") == 1, "Mutable payload starts correctly");
        source.put("value", 4); frame[0] = new Object();
        check(cache.read("result", frame[0], key -> key.equals("result"), calculate[0]).get("value") == 8, "In-place payload changes are detected using detached equality snapshots");
    }

    private static void failures(){
        var graph = new Graph();
        graph.operations.put("result", g -> { throw new IllegalStateException("expected"); });
        try{ graph.read("result"); throw new AssertionError("Expected failure"); }catch(IllegalStateException expected){}
        graph.operations.put("result", g -> 7);
        check(graph.read("result") == 7, "A failed calculation does not poison the recursion guard or dependency collector");
    }

    private static void check(boolean valid, String message){ if(!valid) throw new AssertionError(message); checks++; }
}
