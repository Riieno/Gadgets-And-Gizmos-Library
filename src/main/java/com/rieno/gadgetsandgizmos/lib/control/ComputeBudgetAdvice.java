package com.rieno.gadgetsandgizmos.lib.control;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

// Calculate additional hardware that brings each exhausted resource strictly below full capacity
public final class ComputeBudgetAdvice{
    private ComputeBudgetAdvice(){}
    public record Option(String id, ComputeUpgradeItem.Kind kind, int tier, long capacity, int cores){
        public long contribution(){ return kind == ComputeUpgradeItem.Kind.CPU ? ComputeBudget.cpuNanos(capacity, cores) : capacity; }
    }
    public record Suggestion(Option upgrade, long count){}
    public record Shortage(ComputeUpgradeItem.Kind kind, long used, long capacity, List<Suggestion> alternatives){
        public long excess(){ return Math.max(0, used - capacity); }
        public double percent(){ return capacity > 0 ? used * 100D / capacity : used > 0 ? Double.POSITIVE_INFINITY : 100; }
    }
    public static List<Shortage> shortages(ComputeBudget.Report report, int nodes, int wires, Collection<Option> options){
        List<Shortage> result = new ArrayList<>();
        if(report.required().cpu()) add(result, ComputeUpgradeItem.Kind.CPU, report.cpuLoad(), report.cpuCapacity(), options);
        if(report.required().ram()) add(result, ComputeUpgradeItem.Kind.RAM, report.ramUsed(nodes, wires), report.ramCapacity(), options);
        if(report.required().ssd()) add(result, ComputeUpgradeItem.Kind.SSD, report.storageUsed(nodes), report.ssdCapacity(), options);
        return List.copyOf(result);
    }
    public static boolean exhausted(ComputeBudget.Report report, int nodes, int wires){
        return report.required().cpu() && report.cpuLoad() >= report.cpuCapacity()
                || report.required().ram() && report.ramUsed(nodes, wires) >= report.ramCapacity()
                || report.required().ssd() && report.storageUsed(nodes) >= report.ssdCapacity();
    }
    private static void add(List<Shortage> result, ComputeUpgradeItem.Kind kind, long used, long capacity, Collection<Option> options){
        if(used < capacity) return;
        var alternatives = options.stream().filter(option -> option.kind() == kind && option.contribution() > 0)
                .sorted(java.util.Comparator.comparingInt(Option::tier).thenComparing(Option::id))
                .map(option -> new Suggestion(option, (used - capacity) / option.contribution() + 1)).toList();
        result.add(new Shortage(kind, used, capacity, alternatives));
    }
}
