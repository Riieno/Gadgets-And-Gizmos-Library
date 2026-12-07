package com.rieno.gadgetsandgizmos.lib.graph;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.ToLongFunction;
import java.util.function.Predicate;

// Publish ordered value changes and every execution pulse on the owning thread
public final class GraphRuntimeJournal<V>{
/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        DEFAULTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

    public enum Channel{ INPUT, OUTPUT, VARIABLE, PULSE, STATUS }

    private final int capacity;
    private final long maxWeight;
    private final ToLongFunction<V> weight;
    private long[] eventWeights = new long[0];
    private long retainedWeight;
    private final Map<Channel, Map<String, V>> values = new EnumMap<>(Channel.class);
    private Event<V>[] events;
    private int head, size;
    private UUID streamId = UUID.randomUUID();
    private long sequence;
    private long discardedThrough;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                       FUNCTIONS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

    public GraphRuntimeJournal(int capacity){
        this(capacity, Long.MAX_VALUE, value -> 0);
    }

    /** Bound historical value retention as well as event count; current values remain available for reset snapshots. */
    @SuppressWarnings("unchecked")
    public GraphRuntimeJournal(int capacity, long maxWeight, ToLongFunction<V> weight){
        if(capacity < 1) throw new IllegalArgumentException("Runtime history must be positive");
        if(maxWeight < 1) throw new IllegalArgumentException("Runtime history weight must be positive");
        this.capacity = capacity;
        events = (Event<V>[]) new Event<?>[0];
        this.maxWeight = maxWeight;
        this.weight = Objects.requireNonNull(weight);
        for(Channel channel : Channel.values()) values.put(channel, new LinkedHashMap<>());
    }

    // Record changed values without retaining another complete map for each observer
    public void value(Channel channel, String key, V val, long tick, int revision, UUID playerId){
        if(channel == Channel.PULSE) throw new IllegalArgumentException("Use pulse for execution events");
        Objects.requireNonNull(key, "key");
        V prev = val == null ? values.get(channel).remove(key) : values.get(channel).put(key, val);
        if(Objects.equals(prev, val)) return;
        append(new Event<>(++sequence, tick, revision, playerId, channel, key, val));
    }

    // Equal values and repeated pulses in the same tick remain distinct executions
    public void pulse(String key, long tick, int revision, UUID playerId){
        append(new Event<>(++sequence, tick, revision, playerId, Channel.PULSE,
                Objects.requireNonNull(key, "key"), null));
    }

    // Initialise a reader or explicitly report that its retained history has expired
    public Update<V> read(UUID readerStream, long after){
        return read(readerStream, after, Integer.MAX_VALUE);
    }

    /** Bound incremental batches without skipping events; resets retain a complete current baseline. */
    public Update<V> read(UUID readerStream, long after, int maxEvents){
        return read(readerStream, after, maxEvents, event -> true);
    }

    /** Skip unrelated entries before applying the batch limit, advancing past every examined event. */
    public Update<V> read(UUID readerStream, long after, int maxEvents, Predicate<Event<V>> include){
        return read(readerStream, after, maxEvents, include, false);
    }

    /** Publish the latest value per port in a batch, preserving every pulse and their sequence order.
     * Only this reader's delivery is coalesced; the retained journal and ordinary reads remain lossless.
     */
    public Update<V> readCoalesced(UUID readerStream, long after, int maxEvents, Predicate<Event<V>> include){
        return read(readerStream, after, maxEvents, include, true);
    }

    private Update<V> read(UUID readerStream, long after, int maxEvents, Predicate<Event<V>> include, boolean coalesced){
        if(maxEvents < 1) throw new IllegalArgumentException("A positive event batch is required");
        Objects.requireNonNull(include);
        boolean reset = !streamId.equals(readerStream) || after < 0 || after > sequence
                || after < discardedThrough
                || size > 0 && after < events[head].sequence() - 1;
        List<Event<V>> res = new ArrayList<>();
        if(reset){
            values.forEach((channel, entries) -> entries.forEach((key, val) -> {
                Event<V> event = new Event<>(sequence, 0, 0, null, channel, key, val);
                if(include.test(event)) res.add(event);
            }));
        }else{
            int offset = size == 0 ? 0 : (int)Math.min(size, Math.max(0L, after - events[head].sequence() + 1));
            long through = after;
            Map<ValueKey, Event<V>> latest = coalesced ? new LinkedHashMap<>() : null;
            while(offset < size && (coalesced || res.size() < maxEvents)){
                Event<V> event = events[(head + offset) % events.length];
                if(include.test(event)){
                    if(coalesced){
                        ValueKey key = event.channel() == Channel.PULSE ? null : new ValueKey(event.channel(), event.key());
                        if(res.size() + latest.size() >= maxEvents && (key == null || !latest.containsKey(key))) break;
                        if(key == null) res.add(event); else latest.put(key, event);
                    }else res.add(event);
                }
                offset++;
                through = event.sequence();
            }
            if(coalesced){ res.addAll(latest.values()); res.sort(java.util.Comparator.comparingLong(Event::sequence)); }
            if(offset < size) return new Update<>(streamId, through, false, res);
        }
        return new Update<>(streamId, sequence, reset, res);
    }

    // Start a distinct lifecycle so old observers cannot merge unrelated executions
    public void clear(){
        streamId = UUID.randomUUID();
        sequence = 0;
        discardedThrough = 0;
        events = java.util.Arrays.copyOf(events, 0);
        eventWeights = new long[0];
        head = 0; size = 0; retainedWeight = 0;
        values.values().forEach(Map::clear);
    }

    private void append(Event<V> evt){
        if(size == capacity) discardFirst();
        if(size == events.length) grow();
        int index = (head + size++) % events.length;
        events[index] = evt;
        long weight = evt.value() == null ? 64 : Math.min(maxWeight, Math.max(0, this.weight.applyAsLong(evt.value()))) + 64;
        eventWeights[index] = weight; retainedWeight += weight;
        while(size > 0 && retainedWeight > maxWeight) discardFirst();
    }

    private void discardFirst(){
        discardedThrough = events[head].sequence();
        retainedWeight -= eventWeights[head];
        events[head] = null; eventWeights[head] = 0;
        head = (head + 1) % events.length; size--;
    }

    // Allocate history only while it is used, retaining cursor indexing as the ring grows.
    private void grow(){
        int length = (int)Math.min(capacity, Math.max(16L, size * 2L));
        Event<V>[] next = java.util.Arrays.copyOf(events, length);
        long[] weights = new long[length];
        for(int index = 0; index < size; index++){
            next[index] = events[(head + index) % events.length];
            weights[index] = eventWeights[(head + index) % events.length];
        }
        events = next; eventWeights = weights; head = 0;
    }

    public long retainedWeight(){ return retainedWeight; }

    private record ValueKey(Channel channel, String key){}

    public record Event<V>(long sequence, long tick, int revision, UUID playerId,
                            Channel channel, String key, V value){}

    // A reset restores current values; expired execution events are never fabricated
    public record Update<V>(UUID streamId, long sequence, boolean reset, List<Event<V>> events){
        public Update{ events = List.copyOf(events); }
    }
}
