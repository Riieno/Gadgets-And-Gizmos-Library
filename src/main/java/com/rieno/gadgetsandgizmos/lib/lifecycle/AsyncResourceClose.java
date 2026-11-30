package com.rieno.gadgetsandgizmos.lib.lifecycle;

import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;

// Finish detached resource shutdown without waiting on worker termination on the owning game thread
public final class AsyncResourceClose{
    private static final java.util.concurrent.ExecutorService WORKER = Executors.newFixedThreadPool(2, task -> {
        var thread = new Thread(task, "Gadgets resource shutdown"); thread.setDaemon(true); return thread;
    });
    private AsyncResourceClose(){}

    // Callers must cancel work and detach world-facing state before submitting the remaining thread-safe close
    public static CompletableFuture<Void> submit(AutoCloseable resource){
        Objects.requireNonNull(resource);
        return CompletableFuture.runAsync(() -> {
            try{ resource.close(); }
            catch(InterruptedException failure){ Thread.currentThread().interrupt(); throw new java.util.concurrent.CompletionException(failure); }
            catch(Exception failure){ throw new java.util.concurrent.CompletionException(failure); }
        }, WORKER);
    }
}
