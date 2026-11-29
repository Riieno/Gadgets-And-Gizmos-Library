package com.rieno.gadgetsandgizmos.lib.compat.computercraft;

import dan200.computercraft.core.metrics.Metric;
import dan200.computercraft.core.metrics.Metrics;
import dan200.computercraft.core.metrics.MetricsObserver;

import java.util.concurrent.atomic.AtomicLong;

// Accumulate the time CC:Tweaked spends running one computer on its own and main-thread tasks
public final class ComputerCraftLoadObserver implements MetricsObserver{
    private final AtomicLong nanos = new AtomicLong();

    @Override public void observe(Metric.Counter counter){}

    @Override public void observe(Metric.Event event, long value){
        if(value > 0 && (event == Metrics.COMPUTER_TASKS || event == Metrics.SERVER_TASKS)) nanos.addAndGet(value);
    }

    // Get and clear the measured time since the previous drain
    public long drain(){ return nanos.getAndSet(0); }
}
