package com.rieno.gadgetsandgizmos.lib.graph;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Verify producer-driven refresh, shared readers, lifecycle and bounded ordered history.
public final class GraphObservationChecks{
    private static int checks;

    public static void main(String[] args){
        observation(); produced(); cycles(); history(); coalescedHistory();
        System.out.println("Graph observation checks passed: " + checks + " assertions");
    }

    private static void observation(){
        Map<String, Set<String>> dependencies = new HashMap<>();
        dependencies.put("source", Set.of()); dependencies.put("result", Set.of("source"));
        for(int idx = 0; idx < 512; idx++) dependencies.put("constant" + idx, Set.of());
        Map<String, Integer> evaluations = new HashMap<>(), values = new HashMap<>();
        int[] source = {7};
        @SuppressWarnings("unchecked") GraphObservation<String>[] holder = new GraphObservation[1];
        holder[0] = new GraphObservation<>(dependencies, Set.of("source"), key -> {
            evaluations.merge(key, 1, Integer::sum);
            int value = key.equals("source") ? source[0] : key.equals("result") ? values.getOrDefault("source", 0) * 2 : 1;
            if(!java.util.Objects.equals(values.put(key, value), value)) holder[0].changed(key);
        });
        var plan = holder[0]; Object first = new Object(), second = new Object();
        plan.subscribe(first, Set.copyOf(dependencies.keySet())); plan.flush(0);
        check(values.get("result") == 14, "Dirty dependencies initialize before their consumers in the first flush");
        plan.flush(1);
        int constants = evaluations.get("constant0"), results = evaluations.get("result");
        for(int tick = 2; tick <= 1000; tick++){
            plan.subscribe(first, Set.copyOf(dependencies.keySet())); plan.flush(tick);
            plan.subscribe(second, Set.of("result")); plan.flush(tick);
        }
        check(evaluations.get("constant0") == constants, "An open editor never revisits unchanged constants");
        check(evaluations.get("result") == results, "Equal external results do not refresh their consumers");
        check(evaluations.get("source") == 1001, "Multiple viewers share one external source read per tick");
        source[0] = 9; plan.flush(1001);
        check(values.get("result") == 18, "A producer change reaches its dependent in the same flush");
        plan.unsubscribe(first); int prior = evaluations.get("constant0"); plan.flush(1002);
        check(evaluations.get("constant0") == prior, "Closing one reader removes only its demand");
        plan.unsubscribe(second); long stopped = plan.refreshCount(); plan.flush(1003);
        check(plan.isEmpty() && plan.refreshCount() == stopped, "Closing every reader releases all polling");
        source[0] = 11; plan.subscribe(first, Set.of("result")); plan.flush(1004);
        check(values.get("result") == 22, "Reopening obtains the current value");
        plan.changed("constant0"); plan.flush(1004);
        check(evaluations.get("constant0") == prior, "Unobserved producers do not reactivate unrelated nodes");
    }

    private static void produced(){
        var calls = new java.util.ArrayList<String>();
        var plan = new GraphObservation<>(Map.of("source", Set.<String>of(), "result", Set.of("source")), Set.of("source"), calls::add);
        plan.subscribe(new Object(), Set.of("result")); plan.flush(0); calls.clear();
        plan.produced("source", 1); plan.produced("result", 1); plan.flush(1);
        check(calls.isEmpty(), "Actual execution settles exact ports without a second preview evaluation");
        plan.changed("source"); plan.flush(1);
        check(calls.equals(List.of("result")), "A later same-tick change still invalidates a settled consumer");
        calls.clear(); plan.flush(2);
        check(calls.equals(List.of("source")), "External sources resume polling when execution did not produce them");
    }

    private static void cycles(){
        @SuppressWarnings("unchecked") GraphObservation<String>[] holder = new GraphObservation[1];
        holder[0] = new GraphObservation<>(Map.of("a", Set.of("b"), "b", Set.of("a")), Set.of(), key -> holder[0].changed(key));
        holder[0].subscribe(new Object(), Set.of("a")); holder[0].flush(0);
        check(holder[0].refreshCount() == 2, "Cyclic notifications refresh each node at most once per flush");
    }

    private static void history(){
        var journal = new GraphRuntimeJournal<Integer>(32768);
        var baseline = journal.read(null, 0);
        for(int idx = 0; idx < 30000; idx++) journal.pulse("same", 1, 1, null);
        long sequence = baseline.sequence(); int total = 0;
        while(sequence < 30000){
            var update = journal.read(baseline.streamId(), sequence, 128);
            check(!update.reset() && update.events().size() <= 128, "Reads are bounded without resetting a valid reader");
            for(var event : update.events()) check(event.sequence() == ++sequence, "Repeated equal pulses retain their exact order");
            total += update.events().size();
        }
        check(total == 30000, "Every pulse arrives once across a large backlog");
        for(int idx = 0; idx < 40000; idx++) journal.value(GraphRuntimeJournal.Channel.OUTPUT, "value", idx, idx, 1, UUID.randomUUID());
        var reset = journal.read(baseline.streamId(), 0, 1);
        check(reset.reset() && reset.events().size() == 1 && reset.events().getFirst().value() == 39999, "Expired history restores the current baseline");
        long start = 70000 - 32768;
        var wrapped = journal.read(baseline.streamId(), start, 128);
        check(!wrapped.reset() && wrapped.events().getFirst().sequence() == start + 1, "Wrapped storage supports direct cursor reads");
        journal.clear(); check(journal.read(baseline.streamId(), sequence).reset(), "Clearing creates a distinct stream");
        var filteredStart = journal.read(null, 0);
        for(int index = 0; index < 1000; index++) journal.value(GraphRuntimeJournal.Channel.VARIABLE, "ignored", index, 0, 0, null);
        journal.pulse("selected", 0, 0, null); journal.pulse("selected", 0, 0, null);
        var filtered = journal.read(filteredStart.streamId(), 0, 1, event -> event.channel() == GraphRuntimeJournal.Channel.PULSE);
        check(filtered.events().size() == 1 && filtered.sequence() == 1001, "Unobserved values cannot consume the selected event budget");
        var remaining = journal.read(filtered.streamId(), filtered.sequence(), 1, event -> event.channel() == GraphRuntimeJournal.Channel.PULSE);
        check(remaining.events().size() == 1 && remaining.sequence() == 1002, "Filtering preserves repeated pulses and cursor ordering");
        var weighted = new GraphRuntimeJournal<Integer>(4, 128, value -> value);
        var before = weighted.read(null, 0); weighted.value(GraphRuntimeJournal.Channel.INPUT, "large", 256, 0, 0, null);
        check(weighted.retainedWeight() == 0 && weighted.read(before.streamId(), 0).reset(), "Oversized history retains a recoverable current value");
    }

    private static void coalescedHistory(){
        var journal = new GraphRuntimeJournal<Integer>(32768);
        var baseline = journal.read(null, 0);
        for(int wave = 0; wave < 20; wave++){
            for(int repeat = 0; repeat < 3; repeat++) for(int port = 0; port < 64; port++){
                journal.value(GraphRuntimeJournal.Channel.INPUT, "port" + port, wave * 1000 + repeat, wave, 1, null);
                journal.value(GraphRuntimeJournal.Channel.OUTPUT, "port" + port, wave * 1000 + repeat + 1, wave, 1, null);
            }
            for(int pulse = 0; pulse < 4; pulse++) journal.pulse("same", wave, 1, null);
        }
        journal.value(GraphRuntimeJournal.Channel.OUTPUT, "port0", null, 20, 1, null);
        var lossless = journal.read(baseline.streamId(), 0);
        Map<String, Integer> expected = new HashMap<>(), actual = new HashMap<>();
        var expectedPulses = new java.util.ArrayList<Long>(); var actualPulses = new java.util.ArrayList<Long>();
        for(var event : lossless.events()){
            if(event.channel() == GraphRuntimeJournal.Channel.PULSE) expectedPulses.add(event.sequence());
            else expected.put(event.channel() + "/" + event.key(), event.value());
        }
        long sequence = 0; int delivered = 0;
        while(sequence < lossless.sequence()){
            var update = journal.readCoalesced(baseline.streamId(), sequence, 144, event -> true);
            check(!update.reset() && update.sequence() > sequence && update.events().size() <= 144, "Coalesced delivery makes bounded progress");
            Set<String> seen = new java.util.HashSet<>(); long previous = sequence;
            for(var event : update.events()){
                check(event.sequence() > previous, "Coalesced values and every pulse retain sequence order"); previous = event.sequence();
                if(event.channel() == GraphRuntimeJournal.Channel.PULSE) actualPulses.add(event.sequence());
                else{
                    String key = event.channel() + "/" + event.key();
                    check(seen.add(key), "A publication carries at most one value per channel and port");
                    actual.put(key, event.value());
                }
            }
            sequence = update.sequence(); delivered += update.events().size();
        }
        check(actual.equals(expected), "Bounded coalescing preserves final inputs, outputs and removals");
        check(actualPulses.equals(expectedPulses), "Coalescing preserves every repeated execution pulse exactly once");
        check(delivered < lossless.events().size() / 4, "Rapid value writes cannot create an avoidable publication backlog");
        check(journal.read(baseline.streamId(), 0).equals(lossless), "Coalesced readers never alter lossless history for other readers");
        var reset = journal.readCoalesced(null, 0, 1, event -> event.channel() == GraphRuntimeJournal.Channel.OUTPUT);
        check(reset.reset() && reset.events().size() == 63, "Coalesced reset restores the complete selected baseline despite the incremental limit");
        long filteredSequence = journal.readCoalesced(baseline.streamId(), 0, 1000, event -> event.channel() == GraphRuntimeJournal.Channel.PULSE).sequence();
        check(filteredSequence == lossless.sequence(), "Filtered coalesced reads advance past unrelated values");
    }

    private static void check(boolean valid, String message){ if(!valid) throw new AssertionError(message); checks++; }
}
