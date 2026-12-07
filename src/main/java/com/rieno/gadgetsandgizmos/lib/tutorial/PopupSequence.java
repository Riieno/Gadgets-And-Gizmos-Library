package com.rieno.gadgetsandgizmos.lib.tutorial;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

// Serialize modal screens without consuming a request when another screen interrupts it.
public final class PopupSequence<S>{
    private record Request<S>(String id, int priority, Function<S, S> create){}
    private final Map<String, Request<S>> pending = new LinkedHashMap<>();
    private final int settleTicks;
    private Request<S> active, interrupted;
    private S activeScreen, interruptedScreen, menu;
    private int stableTicks;

    public PopupSequence(int settleTicks){
        if(settleTicks < 1) throw new IllegalArgumentException("A popup queue needs a settling interval");
        this.settleTicks = settleTicks;
    }
    public synchronized boolean enqueue(String id, int priority, Function<S, S> create){
        if(id == null || id.isBlank()) throw new IllegalArgumentException("A popup needs an id");
        return pending.putIfAbsent(id, new Request<>(id, priority, java.util.Objects.requireNonNull(create))) == null;
    }
    public synchronized boolean active(S screen){
        return active != null && activeScreen == screen || interrupted != null && interruptedScreen == screen;
    }
    public synchronized int size(){ return pending.size(); }
    public synchronized boolean cancel(String id){
        var request = pending.remove(id);
        if(request == null) return false;
        if(active == request){ active = null; activeScreen = null; }
        if(interrupted == request){ interrupted = null; interruptedScreen = null; }
        reset(); return true;
    }

    // Only an unchanged eligible screen, with no loading overlay or external guard, may open the next modal.
    public synchronized S next(S current, boolean eligible, boolean blocked){
        if(active != null){
            if(activeScreen == current){ reset(); return null; }
            interrupted = active; interruptedScreen = activeScreen; active = null; activeScreen = null;
        }
        if(interrupted != null && interruptedScreen == current){
            active = interrupted; activeScreen = interruptedScreen; interrupted = null; interruptedScreen = null;
            reset(); return null;
        }
        if(current == null || !eligible || blocked || pending.isEmpty()){ reset(); return null; }
        if(menu != current){ menu = current; stableTicks = 0; }
        if(++stableTicks < settleTicks) return null;
        var request = interrupted != null ? interrupted : pending.values().stream().min(
                Comparator.<Request<S>>comparingInt(Request::priority).reversed().thenComparing(Request::id)).orElseThrow();
        try{
            S screen = request.create().apply(current);
            if(screen == null || screen == current) throw new IllegalArgumentException("A popup must create a separate screen");
            active = request; activeScreen = screen; interrupted = null; interruptedScreen = null;
            reset(); return screen;
        }catch(RuntimeException | Error ex){
            pending.remove(request.id());
            if(interrupted == request){ interrupted = null; interruptedScreen = null; }
            reset(); throw ex;
        }
    }
    // The caller verifies visibility; a foreign screen may return directly to the interrupted instance between ticks.
    public synchronized boolean complete(S screen){
        if(!active(screen)) return false;
        pending.remove(active != null ? active.id() : interrupted.id());
        active = null; activeScreen = null; interrupted = null; interruptedScreen = null;
        reset(); return true;
    }
    private void reset(){ menu = null; stableTicks = 0; }
}
