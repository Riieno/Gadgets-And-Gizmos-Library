package com.rieno.gadgetsandgizmos.lib.control;

import java.util.LinkedHashMap;
import java.util.List;

// Keep one warning per resource in creation order until the condition that caused it is resolved
public final class ComputeLimitWarnings{
    public static final String RAM = "Not enough RAM to create more nodes";
    public static final String SSD = "Not enough SSD storage to save";
    public static final String CPU = "CPU over limit, graph won't execute";
    private final LinkedHashMap<String, String> active = new LinkedHashMap<>();
    private int rejectedNodes, rejectedWires;

    public void ramRejected(int nodes, int wires){
        rejectedNodes = Math.max(0, nodes); rejectedWires = Math.max(0, wires);
        active.put("ram", RAM);
    }
    public void update(ComputeBudget.Report report, int nodes, int wires){
        if(!report.required().ram() || report.ramAllows(nodes + rejectedNodes, wires + rejectedWires)) active.remove("ram");
        set("ssd", SSD, report.required().ssd() && report.storageUsed(nodes) >= report.ssdCapacity());
        set("cpu", CPU, report.required().cpu() && report.cpuLoad() > report.cpuCapacity());
    }
    public List<String> messages(){ return List.copyOf(active.values()); }
    private void set(String key, String message, boolean visible){ if(visible) active.put(key, message); else active.remove(key); }
}
