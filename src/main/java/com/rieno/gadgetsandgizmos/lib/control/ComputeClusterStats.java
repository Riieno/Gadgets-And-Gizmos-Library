package com.rieno.gadgetsandgizmos.lib.control;

import com.rieno.gadgetsandgizmos.lib.discovery.ControllerDiscoveryKind;
import com.rieno.gadgetsandgizmos.lib.discovery.ControllerDiscoveryNode;
import com.rieno.gadgetsandgizmos.lib.graph.GraphServiceKey;
import com.rieno.gadgetsandgizmos.lib.graph.GraphValue;
import com.rieno.gadgetsandgizmos.lib.graph.TargetGraphNodes;
import com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Publish the same installed hardware and pooled workload to displays, graph nodes and other consumers
public final class ComputeClusterStats{
    public static final String DISPLAY_NODE = "acc_display_compute_module_stats";
    public static final String STATS_NODE = "compute_cluster_stats";
    public interface Source{ Map<String, Object> computeClusterStatistics(); }
    public static final GraphServiceKey<Source> SERVICE = new GraphServiceKey<>(
            ResourceLocation.fromNamespaceAndPath("gadgetsngizmos", "compute_cluster_stats"), Source.class);
    private ComputeClusterStats(){}

    public static boolean node(String type){ return DISPLAY_NODE.equals(type) || STATS_NODE.equals(type); }

    public static boolean available(List<UpgradeModuleConnections.Cluster> groups, Collection<ControllerDiscoveryNode> configured){
        return !groups.isEmpty() || configured.stream().anyMatch(target -> target.kind() == ControllerDiscoveryKind.UPGRADE_MODULE);
    }

    public static Map<String, Object> capture(MinecraftServer server, List<UpgradeModuleConnections.Cluster> groups){
        Map<String, Object> clusters = new LinkedHashMap<>();
        List<UpgradeModule> total = new ArrayList<>(), attached = new ArrayList<>();
        for(var group : groups){
            var modules = group.modules();
            var data = new LinkedHashMap<>(describe(server, modules));
            data.put("id", group.id()); data.put("attached", group.attached()); data.put("complete", group.group().complete());
            data.put("members", group.group().members().stream().map(pos -> pos.asLong()).toList());
            var body = WorldSpaces.containingId(group.level(), group.group().origin());
            data.put("sublevel", body == null ? "" : body.toString());
            clusters.put(group.id(), Map.copyOf(data));
            for(var module : modules){ if(!total.contains(module)) total.add(module); if(group.attached() && !attached.contains(module)) attached.add(module); }
        }
        return Map.of("clusters", Map.copyOf(clusters), "total", describe(server, total), "attached", describe(server, attached));
    }

    public static Map<String, Object> describe(MinecraftServer server, List<UpgradeModule> modules){
        var hardware = ComputeResources.hardware(modules);
        var capacity = ComputeBudget.capacity(hardware);
        var usage = ComputeResourcePool.usage(server, modules);
        var files = ComputeMediaUsage.files(server, modules);
        Map<String, Object> upgrades = new LinkedHashMap<>();
        for(var module : modules) for(var inventory : module.inventories()) for(int slot = 0; slot < inventory.getSlots(); slot++){
            var stack = inventory.getStackInSlot(slot);
            if(!(stack.getItem() instanceof ComputeUpgradeItem item) || !module.enabled() || !item.enabled()) continue;
            String id = BuiltInRegistries.ITEM.getKey(item).toString();
            var previous = map(upgrades.get(id));
            upgrades.put(id, Map.of("kind", item.kind().name().toLowerCase(java.util.Locale.ROOT), "tier", item.tier(),
                    "count", number(previous.get("count")) + 1, "capacity", item.capacity(), "cores", item.cores()));
        }
        var result = new LinkedHashMap<String, Object>(report(modules.stream().mapToInt(UpgradeModule::moduleCount).sum(), hardware, upgrades, usage, files));
        var resources = new LinkedHashMap<String, Object>(map(result.get("resources")));
        var effective = ComputeOverclocking.capacity(modules);
        for(String name : List.of("cpu", "ram")){
            var resource = new LinkedHashMap<String, Object>(map(resources.get(name)));
            long base = name.equals("cpu") ? capacity.cpuNanos() : capacity.ramBytes();
            long actual = name.equals("cpu") ? effective.cpuNanos() : effective.ramBytes();
            long used = name.equals("cpu") ? usage.used().cpuNanos() : usage.used().ramBytes();
            resource.put("effective_capacity", actual); resource.put("free", Math.max(0, actual - used));
            resource.put("percent", base <= 0 ? 0D : used * 100D / base);
            resource.put("limit_percent", base <= 0 ? 100D : actual * 100D / base);
            resources.put(name, Map.copyOf(resource));
        }
        result.put("resources", Map.copyOf(resources));
        result.putAll(ComputeOverclocking.telemetry(modules));
        return Map.copyOf(result);
    }

    public static Map<String, Object> report(int modules, List<ComputeResources.Hardware> hardware,
            Map<String, Object> upgrades, ComputeResourcePool.Usage usage, ComputeMediaUsage.Totals files){
        var capacity = ComputeBudget.capacity(hardware);
        long disks = hardware.stream().filter(item -> item.kind() == ComputeUpgradeItem.Kind.MINIDISK).mapToLong(ComputeResources.Hardware::capacity).sum();
        var resources = new LinkedHashMap<String, Object>();
        resources.put("cpu", resource(hardware, ComputeUpgradeItem.Kind.CPU, capacity.cpuNanos(), usage.used().cpuNanos(), usage.demand().cpuNanos(), "ns/tick"));
        resources.put("ram", resource(hardware, ComputeUpgradeItem.Kind.RAM, capacity.ramBytes(), usage.used().ramBytes(), usage.demand().ramBytes(), "bytes"));
        var ssd = new LinkedHashMap<>(resource(hardware, ComputeUpgradeItem.Kind.SSD, capacity.ssdBytes(), usage.used().ssdBytes() + files.ssd(), usage.demand().ssdBytes(), "bytes"));
        ssd.put("files", files.ssd()); resources.put("ssd", Map.copyOf(ssd));
        resources.put("disk", resource(hardware, ComputeUpgradeItem.Kind.MINIDISK, disks, files.disk(), files.disk(), "bytes"));
        return Map.of("modules", modules, "upgrades", Map.copyOf(upgrades),
                "resources", Map.copyOf(resources), "controllers", usage.consumers(), "media_ready", files.ready());
    }

    private static Map<String, Object> resource(List<ComputeResources.Hardware> hardware, ComputeUpgradeItem.Kind kind,
            long capacity, long used, long demand, String unit){
        long count = hardware.stream().filter(item -> item.kind() == kind).count();
        long cores = kind == ComputeUpgradeItem.Kind.CPU ? hardware.stream().filter(item -> item.kind() == kind).mapToLong(ComputeResources.Hardware::cores).sum() : 0;
        return Map.of("count", count, "cores", cores, "capacity", capacity, "used", used, "free", Math.max(0, capacity - used),
                "demand", demand, "percent", capacity > 0 ? used * 100D / capacity : 0D, "unit", unit);
    }

    public static List<ControllerDiscoveryNode> targets(List<UpgradeModuleConnections.Cluster> groups){
        List<ControllerDiscoveryNode> result = new ArrayList<>();
        for(var group : groups){
            var modules = group.modules();
            if(modules.isEmpty() || !(modules.getFirst() instanceof BlockEntity entity)) continue;
            var pos = group.group().origin();
            var body = WorldSpaces.containingId(entity);
            String block = BuiltInRegistries.BLOCK.getKey(entity.getBlockState().getBlock()).toString();
            if(group.attached() && result.stream().noneMatch(target -> target.nodeId().equals("attached")))
                result.add(new ControllerDiscoveryNode("attached", ControllerDiscoveryKind.UPGRADE_MODULE, "compute", block, "Attached", body, pos));
            result.add(new ControllerDiscoveryNode(group.id(), ControllerDiscoveryKind.UPGRADE_MODULE, "compute", block,
                    "Compute Cluster [" + pos.toShortString() + "]", body, pos));
        }
        return List.copyOf(result);
    }

    public static Map<String, Object> selected(Map<String, Object> statistics, GraphValue target){
        CompoundTag data = TargetGraphNodes.payload(target);
        String id = data.getString("NodeId");
        if(id.isBlank() && target != null && "string".equals(target.type())) id = String.valueOf(target.value());
        if(id.isBlank() || id.equalsIgnoreCase("attached")) return map(statistics.get("attached"));
        if(id.equalsIgnoreCase("total")) return map(statistics.get("total"));
        var clusters = map(statistics.get("clusters"));
        if(clusters.containsKey(id)) return map(clusters.get(id));
        if(data.contains("BlockPos")) for(var raw : clusters.values()){
            var cluster = map(raw);
            String body = data.hasUUID("SubLevelId") ? data.getUUID("SubLevelId").toString() : "";
            if(body.equals(cluster.get("sublevel")) && cluster.get("members") instanceof Collection<?> members && members.contains(data.getLong("BlockPos"))) return cluster;
        }
        return Map.of();
    }

    public static ComputeMonitorSnapshot monitor(Map<String, Object> cluster){
        var metrics = new ArrayList<ComputeMonitorSnapshot.Metric>();
        var resources = map(cluster.get("resources"));
        for(var type : ComputeMonitorSnapshot.Resource.values()){
            var resource = map(resources.get(type.name().toLowerCase(java.util.Locale.ROOT)));
            if(number(resource.get("count")) > 0 && number(resource.get("capacity")) > 0)
                metrics.add(new ComputeMonitorSnapshot.Metric(type, number(resource.get("used")), number(resource.get("capacity")),
                        resource.containsKey("effective_capacity") ? number(resource.get("effective_capacity")) : number(resource.get("capacity"))));
        }
        if(Boolean.TRUE.equals(cluster.get("overclocked")) || Boolean.TRUE.equals(cluster.get("thermal_shutdown")))
            metrics.add(new ComputeMonitorSnapshot.Metric(ComputeMonitorSnapshot.Resource.TEMPERATURE,
                    Math.round(((Number)cluster.getOrDefault("temperature", 20D)).doubleValue() * 100), 10300));
        return new ComputeMonitorSnapshot(true, (int)number(cluster.get("modules")), metrics);
    }

    @SuppressWarnings("unchecked") public static Map<String, Object> map(Object value){ return value instanceof Map<?, ?> map ? (Map<String, Object>)map : Map.of(); }
    public static long number(Object value){ return value instanceof Number number ? number.longValue() : 0; }
}
