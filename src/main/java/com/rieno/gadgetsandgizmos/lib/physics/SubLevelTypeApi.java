package com.rieno.gadgetsandgizmos.lib.physics;

import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.resources.ResourceLocation;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Function;

// Let consuming mods classify loaded bodies without exposing their block entity classes to the library
public final class SubLevelTypeApi{
    private static final Map<ResourceLocation, Function<SubLevel, Collection<ResourceLocation>>> CLASSIFIERS = new LinkedHashMap<>();
    private static final Map<SubLevel, Sample> CACHE = new WeakHashMap<>();
    private SubLevelTypeApi(){}

    public static synchronized void register(ResourceLocation id, Function<SubLevel, Collection<ResourceLocation>> classifier){
        if(CLASSIFIERS.putIfAbsent(Objects.requireNonNull(id), Objects.requireNonNull(classifier)) != null)
            throw new IllegalStateException("Sublevel classifier already registered: " + id);
        CACHE.clear();
    }

    public static synchronized void unregister(ResourceLocation id){ CLASSIFIERS.remove(id); CACHE.clear(); }

    // Sample once per server tick across all wearers, without retaining unloaded bodies
    public static synchronized Set<ResourceLocation> types(SubLevel body){
        if(body == null || body.isRemoved() || body.getLevel().isClientSide) return Set.of();
        long tick = body.getLevel().getGameTime();
        Sample previous = CACHE.get(body);
        if(previous != null && previous.tick == tick) return previous.types;
        var types = new LinkedHashSet<ResourceLocation>();
        for(var classifier : CLASSIFIERS.values()){
            var classified = classifier.apply(body);
            if(classified != null) classified.stream().filter(Objects::nonNull).forEach(types::add);
        }
        Set<ResourceLocation> result = Set.copyOf(types);
        CACHE.put(body, new Sample(tick, result));
        return result;
    }

    private record Sample(long tick, Set<ResourceLocation> types){}
}
