package com.rieno.gadgetsandgizmos.lib.graph;

import com.rieno.gadgetsandgizmos.lib.network.CompressedTagCodec;
import com.rieno.gadgetsandgizmos.lib.network.PayloadTransferBudget;
import net.minecraft.nbt.CompoundTag;

import java.util.*;
import java.util.function.Function;

public final class GraphStructuredChecks{
    private static int checks;
    private static long comparisons, copies;

    public static void main(String[] args){
        cache(); demand(); streams(); history(); collections();
        System.out.println("Structured graph checks passed: " + checks + " assertions");
    }

    private record LargeValue(List<Integer> values){
        @Override public boolean equals(Object other){ comparisons++; return other instanceof LargeValue value && values.equals(value.values); }
    }

    private static void cache(){
        List<Integer> data = new ArrayList<>(); for(int index = 0; index < 10000; index++) data.add(index);
        var cache = new GraphIncrementalCache<String, LargeValue>(() -> null, value -> { copies++; return new LargeValue(new ArrayList<>(value.values)); }, false);
        var source = new LargeValue(data);
        Object[] frame = {new Object()};
        int[] calculations = {0}, publications = {0};
        @SuppressWarnings("unchecked") Function<String, LargeValue>[] calculate = new Function[1];
        calculate[0] = key -> {
            calculations[0]++;
            LargeValue value = key.equals("source") ? source : cache.read("source", frame[0], name -> !name.equals("source"), calculate[0], (name, result) -> publications[0]++);
            cache.seed(key, frame[0], value);
            return value;
        };
        for(int tick = 0; tick < 100; tick++){
            frame[0] = new Object();
            for(int field = 0; field < 128; field++) check(cache.read("result", frame[0], name -> !name.equals("source"), calculate[0], (name, value) -> publications[0]++) == source,
                    "Stable structured fan-out reuses the original value");
        }
        check(publications[0] == 2 && copies == 2, "Reads and producer seeds publish and copy each initial output once");
        check(comparisons == 99, "A structured source is compared once per frame, with no comparison on derived cache hits");
        check(calculations[0] == 101, "An unchanged derived map calculates once across frames");
        data.set(1, 900); frame[0] = new Object(); cache.read("result", frame[0], name -> !name.equals("source"), calculate[0], (name, value) -> publications[0]++);
        check(publications[0] == 4, "An in-place external source mutation advances both output revisions");
        check(cache.revision("source") == 2 && cache.revision("result") == 2, "Consumers can track stable per-output revisions");
        var detached = new GraphIncrementalCache<String, LargeValue>(() -> null,
                value -> new LargeValue(new ArrayList<>(value.values)), false, true);
        List<LargeValue> published = new ArrayList<>();
        var previous = detached.read("source", new Object(), key -> false, key -> source, (key, value) -> published.add(value));
        data.set(1, 901);
        check(previous.values.get(1) == 900, "A published mutable source remains stable until the next source revision");
        var current = detached.read("source", new Object(), key -> false, key -> source, (key, value) -> published.add(value));
        check(current != previous && current.values.get(1) == 901 && published.size() == 2, "Source mutation publishes a detached replacement revision");
        detached.seed("event", new Object(), source, (key, value) -> published.add(value));
        data.set(1, 902);
        check(published.get(2).values.get(1) == 901, "Seeded event outputs also detach their source payload");
    }

    private static void demand(){
        var demand = new GraphTelemetryDemand<String>(); var widget = new Object(); var graph = new Object();
        demand.subscribe(widget, List.of("speed", "heading")); demand.subscribe(graph, List.of("heading", "telemetry"));
        check(demand.ports().equals(Set.of("speed", "heading", "telemetry")), "Consumers request the union of needed fields");
        long revision = demand.revision(); demand.subscribe(widget, List.of("speed", "heading"));
        check(demand.revision() == revision, "Repeated subscriptions do not invalidate demand");
        demand.unsubscribe(graph); check(!demand.requested("telemetry") && demand.requested("heading"), "Closing one observer preserves another's fields");
        demand.unsubscribe(widget); check(demand.ports().isEmpty(), "No observers leaves no passive telemetry demand");
    }

    private static CompoundTag number(double value){ var tag = new CompoundTag(); tag.putString("Type", "number"); var payload = new CompoundTag(); payload.putDouble("Value", value); tag.put("Payload", payload); return tag; }
    private static CompoundTag list(int samples, int channel){
        var values = new CompoundTag();
        for(int sample = 0; sample < samples; sample++){
            var row = new CompoundTag(); for(int axis = 0; axis < 4; axis++) row.put("field" + axis, number(Math.sin(sample + channel * 17 + axis)));
            var entry = new CompoundTag(); entry.putString("Type", "map"); entry.put("Payload", row); values.put(Integer.toString(sample), entry);
        }
        var result = new CompoundTag(); result.putString("Type", "list"); result.put("Payload", values); return result;
    }

    private static void streams(){
        var journal = new GraphRuntimeJournal<CompoundTag>(32768, 16 * 1024 * 1024, CompoundTag::sizeInBytes);
        var encoder = new GraphRuntimeValueStream.Encoder<CompoundTag>(CompoundTag::copy);
        var decoder = new GraphRuntimeValueStream.Decoder<CompoundTag>(CompoundTag::copy);
        var baseline = journal.read(null, 0);
        decoder.read(encoder.prepare(baseline)); encoder.commit();
        UUID stream = baseline.streamId(); long sequence = baseline.sequence(), fullBytes = 0, deltaBytes = 0; int pulses = 0;
        Map<String, CompoundTag> mirrored = new HashMap<>();
        for(int tick = 1; tick <= 240; tick++){
            for(int channel = 0; channel < 4; channel++){
                var value = list(tick, channel);
                journal.value(GraphRuntimeJournal.Channel.VARIABLE, "record" + channel, value, tick, 1, null);
            }
            journal.pulse("tick", tick, 1, null); journal.pulse("tick", tick, 1, null);
            var update = journal.read(stream, sequence, 128);
            CompoundTag prepared = encoder.prepare(update);
            // Refused transport must not advance either the encoder's baseline or the reader cursor.
            if(tick % 13 == 0) check(encoder.prepare(update).equals(prepared), "A refused send can be retried against the same baseline");
            fullBytes += CompressedTagCodec.encode(GraphRuntimeNbt.write(update, CompoundTag::copy)).length;
            byte[] encoded = CompressedTagCodec.encode(prepared); deltaBytes += encoded.length;
            var received = decoder.read(CompressedTagCodec.decode(encoded)); encoder.commit();
            for(var event : received.events()){
                if(event.channel() == GraphRuntimeJournal.Channel.PULSE) pulses++;
                else if(event.value() == null) mirrored.remove(event.key()); else mirrored.put(event.key(), event.value());
            }
            for(int channel = 0; channel < 4; channel++) check(mirrored.get("record" + channel).equals(list(tick, channel)), "Structured deltas reconstruct all four recordings exactly");
            stream = update.streamId(); sequence = update.sequence();
            check(journal.retainedWeight() <= 16 * 1024 * 1024, "Growing recordings cannot retain unbounded historical values");
        }
        check(pulses == 480, "Equal repeated pulses remain distinct across value-delta encoding: " + pulses);
        check(deltaBytes * 4 < fullBytes, "Appending recordings transfers deltas rather than repeating their full history");
        for(int tick = 0; tick < 1000; tick++) check(journal.read(stream, sequence, 128).events().isEmpty(), "Completed recordings produce no repeated updates");
        var initial = journal.read(null, 0); var newEncoder = new GraphRuntimeValueStream.Encoder<CompoundTag>(CompoundTag::copy); var newDecoder = new GraphRuntimeValueStream.Decoder<CompoundTag>(CompoundTag::copy);
        check(newDecoder.read(newEncoder.prepare(initial)).events().size() == 4, "Opening the editor after recording restores a complete baseline"); newEncoder.commit();
        journal.value(GraphRuntimeJournal.Channel.VARIABLE, "record0", null, 241, 1, null);
        var removed = journal.read(stream, sequence); var decoded = decoder.read(encoder.prepare(removed)); encoder.commit();
        check(decoded.events().getFirst().value() == null, "Variable removal is explicit in the delta stream");
        var broken = newEncoder.prepare(removed); broken.putLong("Base", 999999);
        try{ newDecoder.read(broken); throw new AssertionError("Expected out-of-order rejection"); }catch(IllegalArgumentException expected){ checks++; }
        System.out.println("240-sample four-list transport: " + fullBytes + " -> " + deltaBytes + " compressed bytes");
    }

    private static void history(){
        var journal = new GraphRuntimeJournal<CompoundTag>(64, 1000, CompoundTag::sizeInBytes);
        var initial = journal.read(null, 0); journal.value(GraphRuntimeJournal.Channel.VARIABLE, "large", list(240, 1), 1, 1, null);
        var reset = journal.read(initial.streamId(), initial.sequence());
        check(reset.reset() && reset.events().size() == 1, "An event larger than history capacity still yields an explicit current-state reset");
        var pulses = new GraphRuntimeJournal<CompoundTag>(1000); var start = pulses.read(null, 0);
        for(int index = 0; index < 300; index++) pulses.pulse("same", 1, 1, null);
        var first = pulses.read(start.streamId(), start.sequence(), 128); var second = pulses.read(first.streamId(), first.sequence(), 128); var third = pulses.read(second.streamId(), second.sequence(), 128);
        check(first.events().size() == 128 && second.events().size() == 128 && third.events().size() == 44 && third.sequence() == 300, "Bounded batches advance only through events actually included");
        var budget = new PayloadTransferBudget<Object>(32L * 1024 * 1024);
        var key = new Object(); check(budget.reserve(key, 8 * 1024 * 1024), "Initial baseline reserves transport bytes");
        for(int tick = 0; tick < 10000; tick++) check(!budget.ready(key) && !budget.reserve(key, 8 * 1024 * 1024), "A slow receiver cannot accumulate duplicate editor baselines");
        check(budget.bytes() == 8 * 1024 * 1024 && budget.pending() == 1, "Queue size stays constant while transfer stalls");
        budget.release(key); check(budget.ready(key), "Completing a transfer admits the next ordered update");
        for(int index = 0; index < 4; index++) check(budget.reserve(index, 8 * 1024 * 1024), "Independent transfers consume the shared connection budget");
        check(!budget.reserve("overflow", 1), "A full queue rejects admission without throwing"); budget.clear();
        check(budget.bytes() == 0 && budget.pending() == 0, "Closing a connection releases all reservations");
    }

    private static void collections(){
        CompoundTag original = list(240, 1).getCompound("Payload"), tail = list(1, 2).getCompound("Payload");
        var appended = GraphNbtCollections.append(original, tail, CompoundTag::copy);
        check(appended.size() == 241 && original.size() == 240, "Append leaves both inputs intact");
        appended.getCompound("0").getCompound("Payload").put("mutated", number(8));
        check(!original.getCompound("0").getCompound("Payload").contains("mutated"), "Published list entries are detached from their inputs");
        var merged = GraphNbtCollections.merge(original, tail, CompoundTag::copy);
        for(String key : Set.copyOf(merged.getCompound("0").getAllKeys())) merged.getCompound("0").remove(key);
        check(!tail.getCompound("0").isEmpty(), "Published map merges are detached");
    }

    private static void check(boolean value, String message){ if(!value) throw new AssertionError(message); checks++; }
}
