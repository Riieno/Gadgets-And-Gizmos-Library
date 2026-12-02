package com.rieno.gadgetsandgizmos.lib.graph;

import net.minecraft.resources.ResourceLocation;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;

// Translate compatible consumers' node types while preserving physical target identifiers
public final class GraphNodeNamespaceAliases{
    private static final Map<String, String[]> ALIASES = new LinkedHashMap<>();
    private GraphNodeNamespaceAliases(){}

    public static synchronized void register(String owner, String alias){
        ResourceLocation.fromNamespaceAndPath(owner, "nodes");
        ResourceLocation.fromNamespaceAndPath(alias, "nodes");
        var previous = ALIASES.getOrDefault(owner, new String[0]);
        for(String value : previous) if(value.equals(alias)) throw new IllegalStateException("Duplicate node namespace alias: " + owner + " / " + alias);
        var next = java.util.Arrays.copyOf(previous, previous.length + 1); next[previous.length] = alias; ALIASES.put(owner, next);
    }

    public static synchronized String resolve(String id, String owner, Predicate<String> registered){
        var aliases = ALIASES.get(owner);
        if(id == null || aliases == null || aliases.length == 0) return id;
        boolean candidate = false;
        for(String alias : aliases) if(id.length() > alias.length() && id.startsWith(alias) && id.charAt(alias.length()) == ':'
                || alias.equals("minecraft") && id.indexOf(':') <= 0){ candidate = true; break; }
        if(!candidate) return id;
        ResourceLocation type = ResourceLocation.tryParse(id == null ? "" : id);
        if(type == null) return id;
        String local = ResourceLocation.fromNamespaceAndPath(owner, type.getPath()).toString();
        return registered.test(local) ? local : id;
    }
}
