package com.rieno.gadgetsandgizmos.lib.graph;

import net.minecraft.resources.ResourceLocation;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

// Translate compatible consumers' node types while preserving physical target identifiers
public final class GraphNodeNamespaceAliases{
    private static final Map<String, Set<String>> ALIASES = new LinkedHashMap<>();
    private GraphNodeNamespaceAliases(){}

    public static synchronized void register(String owner, String alias){
        ResourceLocation.fromNamespaceAndPath(owner, "nodes");
        ResourceLocation.fromNamespaceAndPath(alias, "nodes");
        if(!ALIASES.computeIfAbsent(owner, key -> new LinkedHashSet<>()).add(alias))
            throw new IllegalStateException("Duplicate node namespace alias: " + owner + " / " + alias);
    }

    public static synchronized String resolve(String id, String owner, Predicate<String> registered){
        ResourceLocation type = ResourceLocation.tryParse(id == null ? "" : id);
        if(type == null || !ALIASES.getOrDefault(owner, Set.of()).contains(type.getNamespace())) return id;
        String local = ResourceLocation.fromNamespaceAndPath(owner, type.getPath()).toString();
        return registered.test(local) ? local : id;
    }
}
