package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// Share native actuator ownership across independently registered controller consumers
public final class ControllerRuntimeHooks{
    private static final Map<ResourceLocation, Provider> PROVIDERS = new ConcurrentHashMap<>();

    public interface Provider{
        boolean computing();
        boolean managed(BlockEntity component);
        BlockEntity controller(BlockEntity component);
    }

    private ControllerRuntimeHooks(){}

    public static void register(ResourceLocation owner, Provider provider){
        if(PROVIDERS.putIfAbsent(owner, provider) != null) throw new IllegalArgumentException("Duplicate controller runtime: " + owner);
    }

    public static boolean computing(){ return PROVIDERS.values().stream().anyMatch(Provider::computing); }

    public static boolean managed(BlockEntity component){
        return component != null && PROVIDERS.values().stream().anyMatch(provider -> provider.managed(component));
    }

    public static BlockEntity controller(BlockEntity component){
        for(var provider : PROVIDERS.values()){
            BlockEntity res = provider.controller(component);
            if(res != null) return res;
        }
        return null;
    }
}
