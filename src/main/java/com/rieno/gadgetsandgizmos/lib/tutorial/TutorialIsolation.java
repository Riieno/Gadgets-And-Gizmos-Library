package com.rieno.gadgetsandgizmos.lib.tutorial;

import java.util.function.Supplier;

// Mark calls into a tutorial sandbox so its outgoing traffic and screen changes can be contained.
public final class TutorialIsolation{
    private static Thread owner;
    private static int depth;
    private TutorialIsolation(){}

    // Only the entering thread is isolated, so the integrated server keeps sending normally
    public static boolean active(){ return localActive() || TutorialRuntimeBridge.foreignIsolationActive(); }
    public static boolean localActive(){ return depth > 0 && owner == Thread.currentThread(); }
    public static void run(Runnable action){
        call(() -> { action.run(); return null; });
    }
    public static <T> T call(Supplier<T> action){
        if(depth > 0 && owner != Thread.currentThread()) throw new IllegalStateException("Tutorial sandbox is owned by another thread");
        owner = Thread.currentThread(); depth++;
        try{ return action.get(); }
        finally{ if(--depth == 0) owner = null; }
    }
}
