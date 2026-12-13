package com.rieno.gadgetsandgizmos.lib.control;

import java.util.IdentityHashMap;
import java.util.Map;

// Apply channel values immediately and publish each affected device once after a control pass
public final class ControlChangeBatch implements AutoCloseable{
    private static final ThreadLocal<ControlChangeBatch> CURRENT = new ThreadLocal<>();
    private final ControlChangeBatch parent;
    private final Map<Object, Runnable> changes = new IdentityHashMap<>();
    private boolean closed;

    private ControlChangeBatch(){ parent = CURRENT.get(); CURRENT.set(this); }
    public static ControlChangeBatch open(){ return new ControlChangeBatch(); }

    public static void publish(Object device, Runnable change){
        var batch = CURRENT.get();
        if(batch == null) change.run();
        else batch.changes.put(device, change);
    }

    @Override public void close(){
        if(closed) return;
        if(CURRENT.get() != this) throw new IllegalStateException("Control batches must close in nesting order");
        closed = true;
        if(parent == null) CURRENT.remove(); else CURRENT.set(parent);
        if(parent != null) parent.changes.putAll(changes);
        else for(var change : changes.values()) change.run();
        changes.clear();
    }
}
