package com.rieno.gadgetsandgizmos.lib.graph;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import java.util.HashMap;
import java.util.Map;

// Hold the shared graph registries used by controllers and addon integrations
public final class GraphApi {
    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           Constants
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    private static final GraphNodeRegistry NODES = new GraphNodeRegistry();
    private static final GraphRuntimeRegistry RUNTIMES = new GraphRuntimeRegistry();
    private static final Map<String, GraphNodeRegistry> OWNED_NODES = new HashMap<>();
    private static final Map<String, GraphRuntimeRegistry> OWNED_RUNTIMES = new HashMap<>();

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        PRELOAD / SETUP
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Initialize the graph API
    private GraphApi() {
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           Functions
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Get the nodes
    public static GraphNodeRegistry nodes() {
        return NODES;
    }

    // Get the runtimes
    public static GraphRuntimeRegistry runtimes() {
        return RUNTIMES;
    }

    // Isolate consumer definitions while retaining shared extension nodes
    public static synchronized GraphNodeRegistry nodes(String owner){
        validateOwner(owner);
        return OWNED_NODES.computeIfAbsent(owner, key -> new GraphNodeRegistry(NODES));
    }

    // Keep saved node ids local to their consumer without sharing mutable executors
    public static synchronized GraphRuntimeRegistry runtimes(String owner){
        validateOwner(owner);
        return OWNED_RUNTIMES.computeIfAbsent(owner, key -> new GraphRuntimeRegistry(RUNTIMES));
    }

    private static void validateOwner(String owner){
        if(owner == null || !owner.matches("[a-z0-9_.-]+")) throw new IllegalArgumentException("A mod namespace is required");
    }
}
