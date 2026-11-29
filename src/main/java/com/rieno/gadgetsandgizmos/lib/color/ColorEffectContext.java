package com.rieno.gadgetsandgizmos.lib.color;

// Carry an immutable visual preset from submission into a deferred render command
public final class ColorEffectContext{
    private static final ThreadLocal<Snapshot> CURRENT = new ThreadLocal<>();

    private ColorEffectContext(){}

    public static Snapshot current(){ return CURRENT.get(); }

    public static Scope push(ColorEffectPreset preset, double time){
        Snapshot previous = CURRENT.get();
        CURRENT.set(new Snapshot(preset, time));
        return new Scope(previous);
    }

    public record Snapshot(ColorEffectPreset preset, double time){}

    public interface Carrier{
        Snapshot colorEffectSnapshot();
    }

    public static final class Scope implements AutoCloseable{
        private final Snapshot previous;
        private Scope(Snapshot previous){ this.previous = previous; }
        @Override public void close(){
            if(previous == null) CURRENT.remove();
            else CURRENT.set(previous);
        }
    }
}
