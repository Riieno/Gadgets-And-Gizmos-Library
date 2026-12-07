package com.rieno.gadgetsandgizmos.lib.graph;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/** Refresh demanded previews from producer changes. Only sources without notifications poll each tick.
 * The host supplies structural dependencies and publishes changed results through changed().
 * All access, including subscriptions and producer notifications, belongs on the owning game thread.
 */
public final class GraphObservation<K>{
    private final Map<K, Set<K>> dependencies = new HashMap<>();
    private final Map<K, Set<K>> consumers = new HashMap<>();
    private final Set<K> polled;
    private final Consumer<K> refresh;
    private final Map<Object, Set<K>> readers = new HashMap<>();
    private Set<K> active = Set.of();
    private Set<K> activeSources = Set.of();
    private final LinkedHashSet<K> pending = new LinkedHashSet<>();
    private final Map<K, Long> produced = new HashMap<>();
    private long lastPoll = Long.MIN_VALUE;
    private long refreshCount;

    public GraphObservation(Map<K, ? extends Collection<K>> dependencies, Collection<K> polled, Consumer<K> refresh){
        dependencies.forEach((key, inputs) -> {
            this.dependencies.put(key, Set.copyOf(inputs));
            for(K input : inputs) consumers.computeIfAbsent(input, ignored -> new HashSet<>()).add(key);
        });
        this.polled = Set.copyOf(polled);
        this.refresh = Objects.requireNonNull(refresh);
    }

    /** An unchanged subscription does no structural work. Dependencies are retained across readers. */
    public void subscribe(Object reader, Set<K> requested){
        Objects.requireNonNull(reader);
        Set<K> prev = readers.get(reader);
        if(prev == requested || Objects.equals(prev, requested)) return;
        readers.put(reader, Set.copyOf(requested));
        rebuild();
    }

    public void unsubscribe(Object reader){ if(readers.remove(reader) != null) rebuild(); }
    public boolean isEmpty(){ return readers.isEmpty(); }
    public long refreshCount(){ return refreshCount; }

    /** Producers notify only after a result changes; equal values cannot fan out into evaluations. */
    public void changed(K source){
        for(K consumer : consumers.getOrDefault(source, Set.of())) invalidate(consumer);
    }

    public void invalidate(K key){ if(active.contains(key)) pending.add(key); }

    /** A producer already evaluated this exact port in this tick; observers can use its published result. */
    public void produced(K key, long tick){
        if(!dependencies.containsKey(key)) return;
        produced.put(key, tick); pending.remove(key);
    }

    /** Share external source reads across all readers in a tick. Cycles cannot spin a flush indefinitely. */
    public void flush(long tick){
        if(lastPoll != tick){
            lastPoll = tick;
            for(K key : activeSources) if(produced.getOrDefault(key, Long.MIN_VALUE) != tick) pending.add(key);
        }
        if(pending.isEmpty()) return;
        Set<K> visited = new HashSet<>();
        var deferred = new LinkedHashSet<K>();
        try{
            while(!pending.isEmpty()){
                K key = pending.getFirst();
                if(!active.contains(key)){ pending.remove(key); continue; }
                if(visited.contains(key)){ pending.remove(key); deferred.add(key); continue; }
                refreshDependencies(key, visited);
            }
        }finally{
            pending.addAll(deferred);
        }
    }

    // Resolve dirty inputs before their consumers without using the Java call stack for deep graphs.
    private void refreshDependencies(K root, Set<K> visited){
        Set<K> visiting = new HashSet<>();
        ArrayDeque<Visit<K>> stack = new ArrayDeque<>();
        visiting.add(root);
        stack.push(new Visit<>(root, dependencies.getOrDefault(root, Set.of()).iterator()));
        while(!stack.isEmpty()){
            Visit<K> visit = stack.peek();
            if(visit.inputs().hasNext()){
                K input = visit.inputs().next();
                if(!pending.contains(input) || visited.contains(input) || !visiting.add(input)) continue;
                stack.push(new Visit<>(input, dependencies.getOrDefault(input, Set.of()).iterator()));
                continue;
            }
            stack.pop(); visiting.remove(visit.key()); pending.remove(visit.key()); visited.add(visit.key());
            refreshCount++; refresh.accept(visit.key());
        }
    }

    private record Visit<K>(K key, Iterator<K> inputs){}

    private void rebuild(){
        Set<K> next = new HashSet<>();
        ArrayDeque<K> queue = new ArrayDeque<>();
        readers.values().forEach(queue::addAll);
        while(!queue.isEmpty()){
            K key = queue.removeFirst();
            if(!dependencies.containsKey(key) || !next.add(key)) continue;
            queue.addAll(dependencies.get(key));
        }
        for(K key : next) if(!active.contains(key)) pending.add(key);
        active = Set.copyOf(next);
        pending.retainAll(active);
        Set<K> sources = new HashSet<>(active);
        sources.retainAll(polled);
        activeSources = Set.copyOf(sources);
    }
}
