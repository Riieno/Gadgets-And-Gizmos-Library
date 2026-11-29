package com.rieno.gadgetsandgizmos.lib.client.render;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

// Resolve the first matching look-at overlay without loading its optional implementation
public final class BlockTelemetryOverlays{
    private static final Map<ResourceLocation, Entry> PROVIDERS = new LinkedHashMap<>();
    private BlockTelemetryOverlays(){}
    public static void register(ResourceLocation id, BiFunction<BlockEntity, String, List<Component>> provider){
        register(id, 0, provider);
    }
    // Prefer an owning addon's exact actor data over the generic native fallback
    public static void register(ResourceLocation id, int priority, BiFunction<BlockEntity, String, List<Component>> provider){
        if(PROVIDERS.putIfAbsent(id, new Entry(priority, java.util.Objects.requireNonNull(provider))) != null)
            throw new IllegalArgumentException("Duplicate block telemetry overlay " + id);
    }
    public static List<Component> lines(BlockEntity entity, String namespace){
        if(entity == null) return List.of();
        for(var entry : PROVIDERS.values().stream().sorted(java.util.Comparator.comparingInt(Entry::priority).reversed()).toList()){
            var lines = entry.provider.apply(entity, namespace);
            if(lines != null && !lines.isEmpty()) return List.copyOf(lines);
        }
        return List.of();
    }
    private record Entry(int priority, BiFunction<BlockEntity, String, List<Component>> provider){}
}
