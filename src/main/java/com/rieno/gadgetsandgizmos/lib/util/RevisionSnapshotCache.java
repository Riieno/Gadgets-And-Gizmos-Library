package com.rieno.gadgetsandgizmos.lib.util;

import java.util.Objects;
import java.util.function.Supplier;

// Retain one detached snapshot until its source identity or revision changes on the owning thread
public final class RevisionSnapshotCache<T>{
    private Object source;
    private long revision;
    private T val;
    private boolean present;
    private boolean loading;
    private long generation;

    // Include source replacement even when the new document retains the same saved revision
    // Re-entrant lookups stay unavailable until the current loader has finished
    public T get(Object source, long revision, Supplier<? extends T> loader){
        if(loading) return null;
        if(present && this.source == source && this.revision == revision) return val;
        long started = generation;
        loading = true;
        try{
            T next = Objects.requireNonNull(loader, "loader").get();
            if(generation == started){
                this.source = source;
                this.revision = revision;
                val = next;
                present = true;
            }
            return next;
        }finally{ loading = false; }
    }

    // Release the snapshot when its host or world is unloaded
    public void invalidate(){
        generation++;
        source = null;
        val = null;
        present = false;
    }
}
