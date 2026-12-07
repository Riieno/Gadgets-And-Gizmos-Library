package com.rieno.gadgetsandgizmos.lib.control;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import net.minecraft.nbt.CompoundTag;

import java.util.ArrayList;
import java.util.List;

// Convert installed compute hardware and graph workload into comparable CPU, RAM and SSD budgets
public final class ComputeBudget{
/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        CONSTANTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

    public static final long KIB = 1024L;
    public static final long MIB = KIB * KIB;
    // A 500 MHz single core provides 1024 microseconds of simulated reference work per tick
    public static final int BASELINE_CPU_MHZ = 500;
    public static final long BASELINE_CPU_NANOS = 1_024_000L;
    // Legacy conversion for diagnostic script timings; gameplay uses deterministic source complexity
    public static final double SCRIPT_LOAD_WEIGHT = .5D;
    public static final long NODE_RAM_BYTES = 5 * MIB;
    public static final long WIRE_RAM_BYTES = 512 * KIB;
    // 256 KB stores 50 nodes; wires are not stored separately
    public static final long NODE_STORAGE_BYTES = 256 * KIB / 50;
    public static final Resources BUILT_IN = new Resources(cpuNanos(BASELINE_CPU_MHZ, 1), 256 * MIB, 256 * KIB);

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        FUNCTIONS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

    private ComputeBudget(){}

    // Let a device override server requirements without changing other consumers
    @FunctionalInterface
    public interface RequirementsOverride{
        Requirements computeRequirements(Requirements configured);
    }

    public static Requirements requirements(Object device, Requirements configured){
        return device instanceof RequirementsOverride override
                ? java.util.Objects.requireNonNull(override.computeRequirements(configured)) : configured;
    }

    // Scale the per-tick load capacity with clock speed and core count
    public static long cpuNanos(long mhz, int cores){
        if(mhz <= 0 || cores < 1) return 0;
        return mhz * cores * BASELINE_CPU_NANOS / BASELINE_CPU_MHZ;
    }

    // Get the share of measured script time that counts toward the CPU budget
    public static long scriptLoad(long nanos){ return Math.round(Math.max(0, nanos) * SCRIPT_LOAD_WEIGHT); }

    public static long ramBytes(int nodes, int wires, long reserved){
        return Math.max(0, nodes) * NODE_RAM_BYTES + Math.max(0, wires) * WIRE_RAM_BYTES + Math.max(0, reserved);
    }

    public static long storageBytes(int nodes){ return Math.max(0, nodes) * NODE_STORAGE_BYTES; }

    // Sum every installed CPU, RAM and SSD; removable media does not extend fixed storage
    public static Resources capacity(List<ComputeResources.Hardware> hardware){
        long cpu = 0, ram = 0, ssd = 0;
        for(var item : hardware) switch(item.kind()){
            case CPU -> cpu += cpuNanos(item.capacity(), item.cores());
            case RAM -> ram += Math.max(0, item.capacity());
            case SSD -> ssd += Math.max(0, item.capacity());
            case MINIDISK -> {}
        }
        return new Resources(cpu, ram, ssd);
    }

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        RECORDS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

    // CPU is nanoseconds of average load per tick, RAM and SSD are bytes
    public record Resources(long cpuNanos, long ramBytes, long ssdBytes){
        public static final Resources ZERO = new Resources(0, 0, 0);

        public Resources plus(Resources val){ return new Resources(cpuNanos + val.cpuNanos, ramBytes + val.ramBytes, ssdBytes + val.ssdBytes); }

        // Get the part of a demand that does not fit in a controller's own built-in hardware
        public Resources overflow(Resources builtIn){
            return new Resources(Math.max(0, cpuNanos - builtIn.cpuNanos), Math.max(0, ramBytes - builtIn.ramBytes),
                    Math.max(0, ssdBytes - builtIn.ssdBytes));
        }
    }

    public record Requirements(boolean cpu, boolean ram, boolean ssd){
        public static final Requirements NONE = new Requirements(false, false, false);
        public boolean any(){ return cpu || ram || ssd; }
    }

    // Publish the budget available to one controller; graph counts are supplied by the reader so editors can preview edits
    public record Report(Requirements required, long cpuCapacity, long cpuLoad, long ramCapacity, long ramReserved,
            long ssdCapacity, long ssdUsed, long cpuBaseCapacity, long ramBaseCapacity){
        public static final Report NONE = new Report(Requirements.NONE, 0, 0, 0, 0, 0, 0);

        public Report(Requirements required, long cpuCapacity, long cpuLoad, long ramCapacity, long ramReserved,
                long ssdCapacity, long ssdUsed){
            this(required, cpuCapacity, cpuLoad, ramCapacity, ramReserved, ssdCapacity, ssdUsed, cpuCapacity, ramCapacity);
        }
        public Report(Requirements required, long cpuCapacity, long cpuLoad, long ramCapacity, long ramReserved,
                long ssdCapacity, long ssdUsed, long cpuBaseCapacity){
            this(required, cpuCapacity, cpuLoad, ramCapacity, ramReserved, ssdCapacity, ssdUsed, cpuBaseCapacity, ramCapacity);
        }
        public boolean cpuOverclocked(){ return cpuCapacity > cpuBaseCapacity && cpuBaseCapacity > 0; }
        public boolean ramOverclocked(){ return ramCapacity > ramBaseCapacity && ramBaseCapacity > 0; }
        public boolean overclocked(){ return cpuOverclocked() || ramOverclocked(); }
        public boolean usingOverclock(){
            return cpuOverclocked() && cpuLoad > cpuBaseCapacity && cpuLoad <= cpuCapacity
                    || ramOverclocked() && ramReserved > ramBaseCapacity && ramReserved <= ramCapacity;
        }
        public boolean usingOverclock(int nodes, int wires){
            boolean memory = ramOverclocked() && ramUsed(nodes, wires) > ramBaseCapacity && ramUsed(nodes, wires) <= ramCapacity;
            return (usingOverclock() || memory) && cpuAllows() && ramAllows(nodes, wires) && storageAllows(nodes);
        }
        public long cpuLimitPercent(){ return percent(cpuCapacity, cpuBaseCapacity); }
        public long ramLimitPercent(){ return percent(ramCapacity, ramBaseCapacity); }
        public String cpuUsageText(){ return cpuPercent(cpuLoad) + "%" + (cpuOverclocked() ? " / " + cpuLimitPercent() + "%" : ""); }
        public String ramUsageText(int nodes, int wires){ return ramPercent(nodes, wires) + "%" + (ramOverclocked() ? " / " + ramLimitPercent() + "%" : ""); }

        public long ramUsed(int nodes, int wires){ return ramBytes(nodes, wires, ramReserved); }
        public long ramFree(int nodes, int wires){ return Math.max(0, ramCapacity - ramUsed(nodes, wires)); }
        public boolean ramAllows(int nodes, int wires){ return !required.ram || ramUsed(nodes, wires) <= ramCapacity; }

        // Allow edits that fit, or that do not grow a graph that already exceeds its memory
        public boolean ramAllows(int prevNodes, int prevWires, int nodes, int wires){
            return ramAllows(nodes, wires) || nodes <= prevNodes && wires <= prevWires;
        }

        public int nodeLimit(int nodes, int wires){ return (int)Math.min(Integer.MAX_VALUE, nodes + ramFree(nodes, wires) / NODE_RAM_BYTES); }
        public int wireLimit(int nodes, int wires){ return (int)Math.min(Integer.MAX_VALUE, wires + ramFree(nodes, wires) / WIRE_RAM_BYTES); }

        public boolean cpuAllows(){ return !required.cpu || cpuLoad <= cpuCapacity; }
        public boolean cpuAllows(long load){ return !required.cpu || load <= cpuCapacity; }

        public long storageUsed(int nodes){ return ssdUsed + storageBytes(nodes); }
        public boolean storageAllows(int nodes){ return !required.ssd || storageUsed(nodes) <= ssdCapacity; }

        // Allow saves that fit, or that shrink a graph which no longer fits
        public boolean storageAllows(int prevNodes, int nodes){ return storageAllows(nodes) || nodes < prevNodes; }

        public int storageNodeLimit(int nodes){
            return (int)Math.min(Integer.MAX_VALUE, nodes + Math.max(0, ssdCapacity - storageUsed(nodes)) / NODE_STORAGE_BYTES);
        }

        // Describe each required metric as node, wire, time and byte counts
        public List<Line> lines(int nodes, int wires){
            List<Line> lines = new ArrayList<>();
            if(required.ram) lines.add(new Line("RAM", nodes + "/" + nodeLimit(nodes, wires) + " nodes - "
                    + wires + "/" + wireLimit(nodes, wires) + " wires", !ramAllows(nodes, wires)));
            if(required.cpu || cpuOverclocked()) lines.add(new Line("CPU", cpuUsageText(), cpuLoad > cpuCapacity));
            if(required.ssd) lines.add(new Line("SSD", nodes + "/" + storageNodeLimit(nodes) + " nodes - "
                    + kib(storageUsed(nodes)) + "/" + kib(ssdCapacity) + " KB", !storageAllows(nodes)));
            return List.copyOf(lines);
        }

        // Express a load as a whole percentage of the CPU capacity available to this controller
        public long cpuPercent(long load){ return percent(load, cpuBaseCapacity); }
        public long ramPercent(int nodes, int wires){ return percent(ramUsed(nodes, wires), ramBaseCapacity); }
        public long storagePercent(int nodes){ return percent(storageUsed(nodes), ssdCapacity); }

        // Describe each required metric as a percentage of what is available, for compact readouts
        public List<Line> compactLines(int nodes, int wires){
            List<Line> lines = new ArrayList<>();
            if(required.ram || ramOverclocked()) lines.add(new Line("RAM", ramUsageText(nodes, wires), !ramAllows(nodes, wires)));
            if(required.cpu || cpuOverclocked()) lines.add(new Line("CPU", cpuUsageText(), cpuLoad > cpuCapacity));
            if(required.ssd) lines.add(new Line("SSD", storagePercent(nodes) + "%", !storageAllows(nodes)));
            return List.copyOf(lines);
        }

        private static long percent(long used, long capacity){
            if(capacity <= 0) return used > 0 ? 100 : 0;
            return Math.round(Math.max(0, used) * 100.0D / capacity);
        }

        public CompoundTag toTag(){
            CompoundTag tag = new CompoundTag();
            tag.putBoolean("RequiresCpu", required.cpu);
            tag.putBoolean("RequiresRam", required.ram);
            tag.putBoolean("RequiresSsd", required.ssd);
            tag.putLong("CpuCapacity", cpuCapacity);
            tag.putLong("CpuBaseCapacity", cpuBaseCapacity);
            tag.putLong("CpuLoad", cpuLoad);
            tag.putLong("RamCapacity", ramCapacity);
            tag.putLong("RamBaseCapacity", ramBaseCapacity);
            tag.putLong("RamReserved", ramReserved);
            tag.putLong("SsdCapacity", ssdCapacity);
            tag.putLong("SsdUsed", ssdUsed);
            return tag;
        }

        public static Report fromTag(CompoundTag tag){
            if(tag == null || tag.isEmpty()) return NONE;
            return new Report(new Requirements(tag.getBoolean("RequiresCpu"), tag.getBoolean("RequiresRam"), tag.getBoolean("RequiresSsd")),
                    tag.getLong("CpuCapacity"), tag.getLong("CpuLoad"), tag.getLong("RamCapacity"), tag.getLong("RamReserved"),
                    tag.getLong("SsdCapacity"), tag.getLong("SsdUsed"), tag.contains("CpuBaseCapacity") ? tag.getLong("CpuBaseCapacity") : tag.getLong("CpuCapacity"),
                    tag.contains("RamBaseCapacity") ? tag.getLong("RamBaseCapacity") : tag.getLong("RamCapacity"));
        }
    }

    // A labelled readout such as "RAM" and "12/30 nodes - 15/256 wires"
    public record Line(String label, String value, boolean exceeded){
        public String text(){ return label + ": " + value; }
    }

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        HELPERS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

    private static long kib(long bytes){ return (Math.max(0, bytes) + KIB - 1) / KIB; }
}
