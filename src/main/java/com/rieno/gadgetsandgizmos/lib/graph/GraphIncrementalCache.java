package com.rieno.gadgetsandgizmos.lib.graph;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.BiConsumer;

/** Retains pure outputs between frames, tracking the dependencies actually read by each calculation.
 * Sources are sampled once per frame. Pulses and stateful calculations must remain non-retained.
 * Callers own the cache and access it on their execution thread. Values must have stable equality.
 */
public final class GraphIncrementalCache<K, V>{
    private final Supplier<?> context;
    private final Function<V, V> snapshot;
    private final boolean verifyRetainedValues;
    private final boolean detachSources;
    private final Map<K, Entry> entries = new HashMap<>();
    private final ArrayDeque<Entry> evaluating = new ArrayDeque<>();
    private Object currentContext;

    public GraphIncrementalCache(Supplier<?> context){ this(context, Function.identity()); }

    /** Supply a detached equality snapshot when values expose mutable payloads. */
    public GraphIncrementalCache(Supplier<?> context, Function<V, V> snapshot){
        this(context, snapshot, true);
    }

    /** Immutable calculated results can trust their dependency revisions. Mutable sources still use snapshots. */
    public GraphIncrementalCache(Supplier<?> context, Function<V, V> snapshot, boolean verifyRetainedValues){
        this(context, snapshot, verifyRetainedValues, false);
    }

    /** Detach mutable source results before exposing them to consumers or publication history. */
    public GraphIncrementalCache(Supplier<?> context, Function<V, V> snapshot, boolean verifyRetainedValues, boolean detachSources){
        this.context = Objects.requireNonNull(context);
        this.snapshot = Objects.requireNonNull(snapshot);
        this.verifyRetainedValues = verifyRetainedValues;
        this.detachSources = detachSources;
    }

    /** Read an output using an identity token unique to this evaluation frame. */
    public V read(K key, Object frame, Predicate<K> retained, Function<K, V> calculate){
        return read(key, frame, retained, calculate, null);
    }

    /** Notify once per changed output revision, including sources refreshed while validating dependencies. */
    public V read(K key, Object frame, Predicate<K> retained, Function<K, V> calculate, BiConsumer<K, V> publish){
        checkContext();
        Entry entry = refresh(key, frame, retained, calculate, publish);
        if(!evaluating.isEmpty()) evaluating.peek().reads.put(key, entry.version);
        publish(key, entry, publish);
        return entry.value;
    }

    private Entry refresh(K key, Object frame, Predicate<K> retained, Function<K, V> calculate, BiConsumer<K, V> publish){
        Entry entry = entries.computeIfAbsent(key, ignored -> new Entry());
        if(entry.frame == frame) return entry;
        // Let the caller's recursion guard produce its normal fallback and diagnostic.
        if(entry.busy){
            entry.cyclic = true;
            evaluating.forEach(active -> active.cyclic = true);
            Entry fallback = new Entry();
            fallback.value = calculate.apply(key);
            return fallback;
        }
        entry.busy = true;
        try{
            boolean unchanged = entry.calculated && !entry.cyclic && retained.test(key)
                    && (!verifyRetainedValues || Objects.equals(entry.comparison, entry.value));
            if(unchanged) for(var dependency : entry.dependencies.entrySet()){
                Entry sampled = refresh(dependency.getKey(), frame, retained, calculate, publish);
                publish(dependency.getKey(), sampled, publish);
                if(sampled.version != dependency.getValue()){
                    unchanged = false;
                    break;
                }
            }
            if(!unchanged){
                entry.reads = new LinkedHashMap<>();
                evaluating.push(entry);
                V value;
                try{ value = calculate.apply(key); }
                finally{ evaluating.pop(); }
                for(K dependency : entry.dependencies.keySet()){
                    Entry source = entries.get(dependency);
                    if(source != null) source.consumers.remove(key);
                }
                entry.dependencies = entry.reads;
                entry.reads = null;
                for(K dependency : entry.dependencies.keySet()){
                    Entry source = entries.get(dependency);
                    if(source != null) source.consumers.add(key);
                }
                if(!entry.initialized || !Objects.equals(entry.comparison, value)){
                    entry.version++;
                    entry.comparison = snapshot.apply(value);
                    entry.value = detachSources && !retained.test(key) ? snapshot.apply(value) : value;
                }
                entry.initialized = true;
                entry.calculated = true;
            }
            entry.frame = frame;
            return entry;
        }finally{
            entry.busy = false;
        }
    }

    /** Publish a value produced by an event or a multi-output calculation in this frame. */
    public void seed(K key, Object frame, V value){
        seed(key, frame, value, null);
    }

    /** Publish externally produced values through the same revision gate as calculated outputs. */
    public void seed(K key, Object frame, V value, BiConsumer<K, V> publish){
        checkContext();
        Entry entry = entries.computeIfAbsent(key, ignored -> new Entry());
        if(entry.busy) return;
        if(!entry.initialized || !Objects.equals(entry.comparison, value)){
            entry.version++;
            entry.comparison = snapshot.apply(value);
            entry.value = detachSources ? snapshot.apply(value) : value;
            for(K consumer : Set.copyOf(entry.consumers)) invalidate(consumer);
        }
        entry.initialized = true;
        entry.frame = frame;
        publish(key, entry, publish);
    }

    public long revision(K key){ Entry entry = entries.get(key); return entry == null ? 0 : entry.version; }

    private void publish(K key, Entry entry, BiConsumer<K, V> publish){
        if(publish == null || entry.busy || !entry.initialized || entry.published == entry.version) return;
        publish.accept(key, entry.value);
        entry.published = entry.version;
    }

    private void checkContext(){
        Object next = context.get();
        if(Objects.equals(currentContext, next)) return;
        clear();
        currentContext = next;
    }

    /** Recheck a source and its consumers after a state write within the same frame. */
    public void invalidate(K key){
        Set<K> visited = new HashSet<>();
        var pending = new ArrayDeque<K>();
        pending.add(key);
        while(!pending.isEmpty()){
            K next = pending.removeFirst();
            if(!visited.add(next)) continue;
            Entry entry = entries.get(next);
            if(entry == null) continue;
            entry.frame = null;
            pending.addAll(entry.consumers);
        }
    }

    /** Drop values and dependencies when the compiled program or execution context changes. */
    public void clear(){ entries.clear(); }

    private final class Entry{
        private V value;
        private V comparison;
        private long version;
        private long published;
        private boolean initialized;
        private boolean calculated;
        private boolean busy;
        private boolean cyclic;
        private Object frame;
        private Map<K, Long> dependencies = Map.of();
        private Map<K, Long> reads;
        private final Set<K> consumers = new HashSet<>();
    }
}
