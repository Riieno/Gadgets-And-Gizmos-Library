package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

// Describe only installed cluster hardware, keeping byte and time counters out of client rendering
public record ComputeMonitorSnapshot(boolean active, int modules, List<Metric> metrics){
    public static final String TAG = "ComputeMonitor";
    public static final ComputeMonitorSnapshot NONE = new ComputeMonitorSnapshot(false, 0, List.of());

    public ComputeMonitorSnapshot{ metrics = combineOverclock(metrics); }

    public enum Resource{ CPU, RAM, SSD, DISK, TEMPERATURE, OVERCLOCK,
        // Retain the saved identifier to merge older snapshots into the combined Overclock gauge
        @Deprecated RAM_OVERCLOCK
    }

    public record Metric(Resource resource, long used, long capacity, long effectiveCapacity){
        public Metric(Resource resource, long used, long capacity){ this(resource, used, capacity, capacity); }
        public Metric{
            used = Math.max(0, used);
            capacity = Math.max(0, capacity);
            effectiveCapacity = Math.max(0, effectiveCapacity);
        }
        public long percent(){
            return capacity == 0 ? used == 0 ? 0 : 100 : Math.round(used * 100D / capacity);
        }
        public long limitPercent(){ return capacity <= 0 ? 100 : Math.round(effectiveCapacity * 100D / capacity); }
        public long limitPercent(long extra){ return capacity <= 0 ? 100 : Math.round((capacity + (double)extra) * 100D / capacity); }
        public float fill(){ return capacity == 0 ? used == 0 ? 0 : 1 : (float)Math.min(1, used / (double)capacity); }
    }

    public static ComputeMonitorSnapshot of(int modules, List<ComputeResources.Hardware> hardware,
            ComputeBudget.Resources demand, long ssdFiles, long diskFiles){
        var capacity = ComputeBudget.capacity(hardware);
        long disks = hardware.stream().filter(item -> item.kind() == ComputeUpgradeItem.Kind.MINIDISK)
                .mapToLong(ComputeResources.Hardware::capacity).sum();
        List<Metric> metrics = new ArrayList<>();
        if(capacity.cpuNanos() > 0) metrics.add(new Metric(Resource.CPU, demand.cpuNanos(), capacity.cpuNanos()));
        if(capacity.ramBytes() > 0) metrics.add(new Metric(Resource.RAM, demand.ramBytes(), capacity.ramBytes()));
        if(capacity.ssdBytes() > 0) metrics.add(new Metric(Resource.SSD, demand.ssdBytes() + Math.max(0, ssdFiles), capacity.ssdBytes()));
        if(disks > 0) metrics.add(new Metric(Resource.DISK, diskFiles, disks));
        return new ComputeMonitorSnapshot(true, Math.max(0, modules), metrics);
    }

    // Keep base CPU/RAM percentages and publish their shared overclock gauge
    public static ComputeMonitorSnapshot operating(net.minecraft.server.MinecraftServer server, java.util.Collection<? extends UpgradeModule> modules){
        var list = new ArrayList<UpgradeModule>(modules);
        var base = ComputeBudget.capacity(ComputeResources.hardware(list));
        var effective = ComputeOverclocking.capacity(modules);
        var demand = ComputeResourcePool.usage(server, modules).used();
        var result = new ArrayList<>(thermal(modules).metrics());
        if(base.cpuNanos() > 0) result.addFirst(new Metric(Resource.CPU, demand.cpuNanos(), base.cpuNanos(), effective.cpuNanos()));
        if(base.ramBytes() > 0) result.add(new Metric(Resource.RAM, demand.ramBytes(), base.ramBytes(), effective.ramBytes()));
        return new ComputeMonitorSnapshot(true, modules.stream().mapToInt(UpgradeModule::moduleCount).sum(), result);
    }

    public static ComputeMonitorSnapshot thermal(java.util.Collection<? extends UpgradeModule> modules){
        var data = ComputeOverclocking.telemetry(modules);
        boolean visible = Boolean.TRUE.equals(data.get("overclocked")) || Boolean.TRUE.equals(data.get("thermal_shutdown"));
        return new ComputeMonitorSnapshot(visible, modules.stream().mapToInt(UpgradeModule::moduleCount).sum(), visible
                ? List.of(new Metric(Resource.TEMPERATURE, Math.round(((Number)data.get("temperature")).doubleValue() * 100), 10300)) : List.of());
    }

    // CPU time and RAM bytes cannot be added; show the resource nearest its own overclock limit
    private static List<Metric> combineOverclock(List<Metric> input){
        var cpuBoost = input.stream().filter(metric -> metric.resource() == Resource.OVERCLOCK).findFirst().orElse(null);
        var ramBoost = input.stream().filter(metric -> metric.resource() == Resource.RAM_OVERCLOCK).findFirst().orElse(null);
        boolean explicit = input.stream().anyMatch(metric -> (metric.resource() == Resource.CPU || metric.resource() == Resource.RAM)
                && metric.effectiveCapacity() > metric.capacity());
        boolean available = false;
        double fraction = 0;
        var result = new ArrayList<Metric>();
        for(var original : input){
            if(original.resource() == Resource.OVERCLOCK || original.resource() == Resource.RAM_OVERCLOCK) continue;
            var metric = original;
            var legacy = metric.resource() == Resource.CPU ? cpuBoost : metric.resource() == Resource.RAM ? ramBoost : null;
            if(!explicit && legacy != null){
                long effective = metric.capacity() > Long.MAX_VALUE - legacy.capacity() ? Long.MAX_VALUE : metric.capacity() + legacy.capacity();
                metric = new Metric(metric.resource(), metric.used(), metric.capacity(), effective);
            }
            if((metric.resource() == Resource.CPU || metric.resource() == Resource.RAM) && metric.effectiveCapacity() > metric.capacity()){
                available = true;
                fraction = Math.max(fraction, Math.max(0, metric.used() - metric.capacity()) / (double)(metric.effectiveCapacity() - metric.capacity()));
            }
            result.add(metric);
        }
        if(!available && (cpuBoost != null || ramBoost != null)){
            available = true;
            if(cpuBoost != null && cpuBoost.capacity() > 0) fraction = Math.max(fraction, cpuBoost.used() / (double)cpuBoost.capacity());
            if(ramBoost != null && ramBoost.capacity() > 0) fraction = Math.max(fraction, ramBoost.used() / (double)ramBoost.capacity());
        }
        if(available) result.add(new Metric(Resource.OVERCLOCK, Math.round(Math.min(Long.MAX_VALUE, fraction * 1_000_000)), 1_000_000));
        return List.copyOf(result);
    }

    public CompoundTag toTag(){
        var tag = new CompoundTag();
        tag.putBoolean("Active", active);
        tag.putInt("Modules", modules);
        var entries = new ListTag();
        for(var metric : metrics){
            var entry = new CompoundTag();
            entry.putString("Resource", metric.resource().name());
            entry.putLong("Used", metric.used());
            entry.putLong("Capacity", metric.capacity());
            entry.putLong("EffectiveCapacity", metric.effectiveCapacity());
            entries.add(entry);
        }
        tag.put("Metrics", entries);
        return tag;
    }

    public static ComputeMonitorSnapshot fromTag(CompoundTag tag){
        if(!tag.getBoolean("Active")) return NONE;
        var metrics = new ArrayList<Metric>();
        var entries = tag.getList("Metrics", Tag.TAG_COMPOUND);
        for(Resource resource : Resource.values()){
            for(int index = 0; index < entries.size(); index++){
                var entry = entries.getCompound(index);
                if(!resource.name().equals(entry.getString("Resource"))) continue;
                if(entry.getLong("Capacity") > 0) metrics.add(new Metric(resource, entry.getLong("Used"), entry.getLong("Capacity"),
                        entry.contains("EffectiveCapacity") ? entry.getLong("EffectiveCapacity") : entry.getLong("Capacity")));
                break;
            }
        }
        return new ComputeMonitorSnapshot(true, Math.max(0, tag.getInt("Modules")), metrics);
    }
}
