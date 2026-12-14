package com.rieno.gadgetsandgizmos.lib.scm;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

// Sample temporary gain overrides without changing the host's persisted tuning profile
public final class ScmTuningSourceRegistry{
    private static final Map<ResourceLocation, Source> SOURCES = new LinkedHashMap<>();

    private ScmTuningSourceRegistry(){}

    @FunctionalInterface public interface Source{ ScmPidTuning sample(BlockEntity host); }

    public static synchronized void register(ResourceLocation id, Source source){
        if(SOURCES.putIfAbsent(Objects.requireNonNull(id), Objects.requireNonNull(source)) != null)
            throw new IllegalStateException("Duplicate SCM tuning source " + id);
    }

    // Registration order resolves competing sources; unavailable sources return an empty snapshot
    public static ScmPidTuning sample(BlockEntity host){
        java.util.List<Source> sources;
        synchronized(ScmTuningSourceRegistry.class){ sources = java.util.List.copyOf(SOURCES.values()); }
        ScmPidTuning result = new ScmPidTuning();
        for(Source source : sources) result.fillMissing(Objects.requireNonNull(source.sample(host)));
        return result;
    }
}
