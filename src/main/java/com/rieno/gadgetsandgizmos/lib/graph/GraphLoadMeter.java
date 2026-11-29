package com.rieno.gadgetsandgizmos.lib.graph;

// Average recent per-tick execution time for budget checks without per-node profiling
public final class GraphLoadMeter{
    public static final int DEFAULT_WINDOW = 100;
    // Samples required before a measurement is trusted for budgets, so warm-up work cannot decide them
    public static final int WARMUP_SAMPLES = 20;
    private final long[] samples;
    private int count, next;
    private long total;

    public GraphLoadMeter(){ this(DEFAULT_WINDOW); }

    public GraphLoadMeter(int window){
        if(window < 1) throw new IllegalArgumentException("The load window needs at least one sample");
        samples = new long[window];
    }

    public void sample(long nanos){
        long val = Math.max(0, nanos);
        if(count == samples.length) total -= samples[next];
        else count++;
        samples[next] = val;
        total += val;
        next = (next + 1) % samples.length;
    }

    public long averageNanos(){ return count == 0 ? 0 : total / count; }
    public int samples(){ return count; }

    // Average the recent samples without their slowest tenth, so one-off JIT or GC pauses do not decide a budget
    public long steadyAverageNanos(){
        if(count == 0) return 0;
        long[] sorted = java.util.Arrays.copyOf(samples, count);
        java.util.Arrays.sort(sorted);
        int kept = Math.max(1, count - count / 10);
        long sum = 0;
        for(int idx = 0; idx < kept; idx++) sum += sorted[idx];
        return sum / kept;
    }

    // Get the steady average once enough samples exist, otherwise zero
    public long settledNanos(){ return count < WARMUP_SAMPLES ? 0 : steadyAverageNanos(); }

    public void reset(){
        java.util.Arrays.fill(samples, 0);
        count = 0;
        next = 0;
        total = 0;
    }
}
