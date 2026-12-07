package com.rieno.gadgetsandgizmos.lib.graph;

import com.rieno.gadgetsandgizmos.lib.nbt.CompoundTagDelta;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.HashMap;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/** Per-reader structured value deltas. Commit encoded state only after its ordered transfer is accepted. */
public final class GraphRuntimeValueStream{
    private GraphRuntimeValueStream(){}
    private record Key(GraphRuntimeJournal.Channel channel, String port){}

    /** Detach values once on the owner thread before per-reader delta preparation on workers.
     * The supplied encoder must return immutable owned or shared read-only tags.
     */
    public static <V> GraphRuntimeJournal.Update<CompoundTag> snapshot(GraphRuntimeJournal.Update<V> update, Function<V, CompoundTag> encode){
        var events = new java.util.ArrayList<GraphRuntimeJournal.Event<CompoundTag>>(update.events().size());
        for(var event : update.events()) events.add(new GraphRuntimeJournal.Event<>(event.sequence(), event.tick(), event.revision(), event.playerId(),
                event.channel(), event.key(), event.value() == null ? null : encode.apply(event.value())));
        return new GraphRuntimeJournal.Update<>(update.streamId(), update.sequence(), update.reset(), events);
    }

    /** Share immutable value encoding across readers in one host-defined publication epoch.
     * Returned tags are borrowed and must never be mutated. The byte cap bounds retention within an epoch.
     */
    public static final class EncodingCache<V>{
        private final Function<V, CompoundTag> encode;
        private final long limit;
        private final java.util.IdentityHashMap<V, CompoundTag> values = new java.util.IdentityHashMap<>();
        private long epoch = Long.MIN_VALUE, bytes;
        public EncodingCache(Function<V, CompoundTag> encode, long byteLimit){
            this.encode = java.util.Objects.requireNonNull(encode);
            if(byteLimit < 0) throw new IllegalArgumentException("Negative encoding cache budget");
            limit = byteLimit;
        }
        public CompoundTag encode(V value, long epoch){
            if(this.epoch != epoch){ values.clear(); bytes = 0; this.epoch = epoch; }
            var encoded = values.get(value); if(encoded != null) return encoded;
            encoded = encode.apply(value); long size = encoded.sizeInBytes();
            if(values.size() < 4096 && size <= limit - bytes){ values.put(value, encoded); bytes += size; }
            return encoded;
        }
        public void clear(){ values.clear(); bytes = 0; epoch = Long.MIN_VALUE; }
    }

    public static final class Encoder<V>{
        private final Function<V, CompoundTag> encode;
        private Map<Key, CompoundTag> values = new HashMap<>();
        private UUID stream;
        private long sequence;
        private Prepared prepared;

        public Encoder(Function<V, CompoundTag> encode){ this.encode = encode; }

        public CompoundTag prepare(GraphRuntimeJournal.Update<V> update){
            boolean reset = update.reset() || !update.streamId().equals(stream);
            Map<Key, CompoundTag> next = new HashMap<>();
            Set<Key> removed = new HashSet<>();
            CompoundTag root = new CompoundTag();
            root.putUUID("Stream", update.streamId()); root.putLong("Sequence", update.sequence()); root.putBoolean("Reset", reset);
            root.putLong("Base", reset ? -1 : sequence);
            root.putBoolean("StructuredDeltas", true);
            var encoded = new java.util.IdentityHashMap<V, CompoundTag>();
            ListTag entries = new ListTag();
            for(var event : update.events()){
                CompoundTag entry = new CompoundTag();
                entry.putLong("Sequence", event.sequence()); entry.putLong("Tick", event.tick()); entry.putInt("Revision", event.revision());
                if(event.playerId() != null) entry.putUUID("Player", event.playerId());
                entry.putString("Channel", event.channel().name()); entry.putString("Key", event.key());
                Key key = new Key(event.channel(), event.key());
                if(event.value() != null){
                    CompoundTag value = encoded.computeIfAbsent(event.value(), encode);
                    CompoundTag previous = next.containsKey(key) ? next.get(key) : reset || removed.contains(key) ? null : values.get(key);
                    next.put(key, value); removed.remove(key);
                    if(!reset && previous != null){
                        CompoundTag delta = CompoundTagDelta.between(previous, value);
                        if(delta.sizeInBytes() < value.sizeInBytes()) entry.put("ValueDelta", delta);
                        else entry.put("Value", value);
                    }else entry.put("Value", value);
                }else if(event.channel() != GraphRuntimeJournal.Channel.PULSE){ next.remove(key); removed.add(key); }
                entries.add(entry);
            }
            root.put("Events", entries);
            prepared = new Prepared(update.streamId(), update.sequence(), reset, next, removed);
            return root;
        }

        public void commit(){
            if(prepared == null) throw new IllegalStateException("No prepared runtime update");
            stream = prepared.stream; sequence = prepared.sequence;
            if(prepared.reset) values.clear();
            prepared.removed.forEach(values::remove);
            values.putAll(prepared.values); prepared = null;
        }

        public void clear(){ values.clear(); stream = null; sequence = 0; prepared = null; }
        private record Prepared(UUID stream, long sequence, boolean reset, Map<Key, CompoundTag> values, Set<Key> removed){}
    }

    public static final class Decoder<V>{
        private final Function<CompoundTag, V> decode;
        private Map<Key, CompoundTag> values = new HashMap<>();
        private UUID stream;
        private long sequence;

        public Decoder(Function<CompoundTag, V> decode){ this.decode = decode; }

        public GraphRuntimeJournal.Update<V> read(CompoundTag root){
            if(!root.getBoolean("StructuredDeltas")){
                clear();
                return GraphRuntimeNbt.read(root, decode);
            }
            UUID nextStream = root.getUUID("Stream");
            boolean reset = root.getBoolean("Reset");
            if(!reset && (!nextStream.equals(stream) || root.getLong("Base") != sequence))
                throw new IllegalArgumentException("Runtime delta baseline does not match");
            Map<Key, CompoundTag> next = new HashMap<>();
            Set<Key> removed = new HashSet<>();
            CompoundTag expanded = root.copy();
            var entries = expanded.getList("Events", Tag.TAG_COMPOUND);
            for(int index = 0; index < entries.size(); index++){
                CompoundTag entry = entries.getCompound(index);
                Key key = new Key(GraphRuntimeJournal.Channel.valueOf(entry.getString("Channel")), entry.getString("Key"));
                if(entry.contains("ValueDelta", Tag.TAG_COMPOUND)){
                    CompoundTag previous = next.containsKey(key) ? next.get(key) : reset || removed.contains(key) ? null : values.get(key);
                    if(previous == null) throw new IllegalArgumentException("Missing runtime value baseline");
                    CompoundTag value = previous.copy();
                    CompoundTagDelta.apply(value, entry.getCompound("ValueDelta"));
                    entry.remove("ValueDelta"); entry.put("Value", value);
                }
                if(entry.contains("Value", Tag.TAG_COMPOUND)){ next.put(key, entry.getCompound("Value")); removed.remove(key); }
                else if(key.channel != GraphRuntimeJournal.Channel.PULSE){ next.remove(key); removed.add(key); }
            }
            var result = GraphRuntimeNbt.read(expanded, decode);
            if(reset) values.clear();
            removed.forEach(values::remove); values.putAll(next);
            stream = nextStream; sequence = result.sequence();
            return result;
        }

        public void clear(){ values.clear(); stream = null; sequence = 0; }
    }
}
