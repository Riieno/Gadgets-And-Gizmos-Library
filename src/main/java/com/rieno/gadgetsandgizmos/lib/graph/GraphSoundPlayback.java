package com.rieno.gadgetsandgizmos.lib.graph;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

// Retain execution-started sounds while their ordinary control inputs remain live
public final class GraphSoundPlayback{
    private final Map<String, Settings> active = new LinkedHashMap<>();

    public record Settings(String sound, boolean world, double x, double y, double z,
                           float volume, float pitch, boolean loop){
        public Settings{
            sound = sound == null ? "" : sound.trim();
            x = Double.isFinite(x) ? x : 0;
            y = Double.isFinite(y) ? y : 0;
            z = Double.isFinite(z) ? z : 0;
            volume = Float.isFinite(volume) ? Math.clamp(volume, 0, 16) : 1;
            pitch = Float.isFinite(pitch) ? Math.clamp(pitch, .01F, 4) : 1;
        }
    }

    public void start(String id, Settings settings){ active.put(id, settings); }
    public boolean stop(String id){ return active.remove(id) != null; }
    public Settings settings(String id){ return active.get(id); }
    public boolean isEmpty(){ return active.isEmpty(); }
    public Set<String> ids(){ return Set.copyOf(active.keySet()); }
    public void clear(){ active.clear(); }

    // Changing controls never starts a sound or selects another sound event
    public Settings update(String id, Settings controls){
        var previous = active.get(id);
        if(previous == null) return null;
        var next = new Settings(previous.sound(), controls.world(), controls.x(), controls.y(), controls.z(),
                controls.volume(), controls.pitch(), controls.loop());
        if(previous.equals(next)) return null;
        active.put(id, next);
        return next;
    }
}
