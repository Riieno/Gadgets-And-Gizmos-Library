package com.rieno.gadgetsandgizmos.lib.graph;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;

// Reset submitted text once per submission using the owning world's tick clock
public final class HudTextInputReset{
    public static final String RESET = "Reset";
    public static final String RESET_TIME = "ResetTime";
    public static final double DEFAULT_SECONDS = 1;
    private final Map<String, Timer> timers = new HashMap<>();

    private static final class Timer{
        private long submitted;
        private long started;
        private boolean running;
        private Timer(long tick){ submitted = tick; started = tick; running = true; }
    }

    // Defaults are opt-in so existing text controls retain their submitted values
    public static void applyDefaults(CompoundTag element){
        if(!"text_input".equals(element.getString("Type"))) return;
        if(!element.contains(RESET)) element.putBoolean(RESET, false);
        if(!element.contains(RESET_TIME)) element.putDouble(RESET_TIME, DEFAULT_SECONDS);
    }

    public boolean isEmpty(){ return timers.isEmpty(); }

    // Keep otherwise idle hosts ticking only while a countdown is running
    public boolean hasRunning(){
        for(Timer timer : timers.values()) if(timer.running) return true;
        return false;
    }

    public void submitted(String key, long tick){ timers.put(key, new Timer(tick)); }

    // Disabling cancels the countdown; enabling starts a new one for the retained submission
    public boolean update(String key, boolean enabled, double seconds, long tick){
        Timer timer = timers.get(key);
        if(timer == null) return false;
        if(!enabled){ timer.running = false; return false; }
        if(!timer.running || tick < timer.started){ timer.started = tick; timer.running = true; }
        double delay = Double.isFinite(seconds) ? Math.max(0, seconds) : DEFAULT_SECONDS;
        if((double)tick - timer.started < Math.ceil(delay * 20)) return false;
        timers.remove(key);
        return true;
    }

    public void retainKeys(Predicate<String> valid){ timers.keySet().removeIf(key -> !valid.test(key)); }
    public void clear(){ timers.clear(); }

    public CompoundTag save(){
        CompoundTag result = new CompoundTag();
        timers.forEach((key, timer) -> {
            CompoundTag entry = new CompoundTag();
            entry.putLong("Submitted", timer.submitted); entry.putLong("Started", timer.started);
            entry.putBoolean("Running", timer.running); result.put(key, entry);
        });
        return result;
    }

    public void load(CompoundTag data){
        timers.clear();
        for(String key : data.getAllKeys()){
            if(!data.contains(key, Tag.TAG_COMPOUND)) continue;
            CompoundTag entry = data.getCompound(key);
            Timer timer = new Timer(entry.getLong("Submitted"));
            timer.started = entry.getLong("Started"); timer.running = entry.getBoolean("Running");
            timers.put(key, timer);
        }
    }
}
