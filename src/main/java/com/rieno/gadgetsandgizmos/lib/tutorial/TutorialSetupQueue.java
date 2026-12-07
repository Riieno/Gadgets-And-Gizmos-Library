package com.rieno.gadgetsandgizmos.lib.tutorial;

import java.util.ArrayDeque;
import java.util.List;
import java.util.function.Predicate;

// Replay one setup action per rendered frame so the next action sees the newly opened screen or panel.
public final class TutorialSetupQueue{
    private final ArrayDeque<GuidedTutorial.Setup> pending = new ArrayDeque<>();
    private final long timeoutMillis;
    private long waitingSince = -1;
    private int failed;
    private long revision;

    public TutorialSetupQueue(){ this(2000); }
    public TutorialSetupQueue(long timeoutMillis){
        if(timeoutMillis < 1) throw new IllegalArgumentException("Setup timeout must be positive");
        this.timeoutMillis = timeoutMillis;
    }
    public void begin(List<GuidedTutorial.Setup> actions){
        clear();
        pending.addAll(actions);
    }
    public void clear(){ pending.clear(); waitingSince = -1; failed = 0; revision++; }
    public boolean pending(){ return !pending.isEmpty(); }
    public int failed(){ return failed; }
    public GuidedTutorial.Setup current(){ return pending.peekFirst(); }

    // A missing rendered target can appear on a later frame. A failed action stops the remaining sequence.
    public void advance(long now, Predicate<GuidedTutorial.Setup> ready, Predicate<GuidedTutorial.Setup> apply){
        if(pending.isEmpty()) return;
        var setup = pending.getFirst();
        long currentRevision = revision;
        boolean available = ready.test(setup);
        if(revision != currentRevision) return;
        if(!available){
            if(waitingSince < 0) waitingSince = now;
            if(now - waitingSince >= timeoutMillis){ failed = pending.size(); pending.clear(); }
            return;
        }
        boolean applied = apply.test(setup);
        if(revision != currentRevision) return;
        if(!applied){ failed = pending.size(); pending.clear(); return; }
        pending.removeFirst();
        waitingSince = -1;
    }
}
