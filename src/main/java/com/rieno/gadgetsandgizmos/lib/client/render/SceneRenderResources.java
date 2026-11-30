package com.rieno.gadgetsandgizmos.lib.client.render;

// Bound secondary terrain scratch storage without limiting the geometry it can build
public final class SceneRenderResources{
    private static final int SECONDARY_WORKERS = 1;
    private static final int SECONDARY_INITIAL_VERTICES = 4096;

    private SceneRenderResources(){}

    public static int workerThreads(int requested, boolean secondary){
        return secondary ? Math.min(requested, SECONDARY_WORKERS) : requested;
    }
    // This is an initial capacity; the terrain builder retains its normal buffer growth
    public static int initialMeshVertices(int requested, boolean secondary){
        return secondary ? Math.min(requested, SECONDARY_INITIAL_VERTICES) : requested;
    }
}
