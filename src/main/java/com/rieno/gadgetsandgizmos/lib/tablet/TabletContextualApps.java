package com.rieno.gadgetsandgizmos.lib.tablet;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

// Offer registered apps only while a placed tablet is mounted on a block they support
public final class TabletContextualApps{
    private static final Map<ResourceLocation, Predicate<BlockEntity>> APPS = new LinkedHashMap<>();
    private TabletContextualApps(){}

    // Mark an app as contextual; it is hidden from catalogues and shown only for supported blocks
    public static void register(ResourceLocation app, Predicate<BlockEntity> supports){
        Objects.requireNonNull(app, "app");
        Objects.requireNonNull(supports, "supports");
        synchronized(APPS){ APPS.put(app, supports); }
    }

    public static boolean contextual(ResourceLocation app){
        if(app == null) return false;
        synchronized(APPS){ return APPS.containsKey(app); }
    }

    // Check one app against the block a placed tablet is mounted on
    public static boolean supports(ResourceLocation app, BlockEntity support){
        if(app == null || support == null) return false;
        Predicate<BlockEntity> test;
        synchronized(APPS){ test = APPS.get(app); }
        return test != null && test.test(support);
    }

    // Get every contextual app offered for the mounted block
    public static List<ResourceLocation> available(BlockEntity support){
        if(support == null) return List.of();
        List<Map.Entry<ResourceLocation, Predicate<BlockEntity>>> entries;
        synchronized(APPS){ entries = List.copyOf(APPS.entrySet()); }
        List<ResourceLocation> res = new ArrayList<>();
        for(var entry : entries) if(entry.getValue().test(support)) res.add(entry.getKey());
        return List.copyOf(res);
    }
}
