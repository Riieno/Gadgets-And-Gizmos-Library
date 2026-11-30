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

    public ComputeMonitorSnapshot{ metrics = List.copyOf(metrics); }

    public enum Resource{ CPU, RAM, SSD, DISK }

    public record Metric(Resource resource, long used, long capacity){
        public Metric{
            used = Math.max(0, used);
            capacity = Math.max(0, capacity);
        }
        public long percent(){
            return capacity == 0 ? used == 0 ? 0 : 100 : Math.round(used * 100D / capacity);
        }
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
                if(entry.getLong("Capacity") > 0) metrics.add(new Metric(resource, entry.getLong("Used"), entry.getLong("Capacity")));
                break;
            }
        }
        return new ComputeMonitorSnapshot(true, Math.max(0, tag.getInt("Modules")), metrics);
    }
}
