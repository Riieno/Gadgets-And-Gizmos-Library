package com.rieno.gadgetsandgizmos.lib.media;

import net.minecraft.server.MinecraftServer;
import java.util.*;

// Relay a loaded tablet's timeline while expiring sources which stop ticking.
public final class WirelessMedia{
    private static final Map<MinecraftServer, Map<UUID, Sample>> SERVERS = new WeakHashMap<>();
    private WirelessMedia(){}
    public static void observe(MinecraftServer server, UUID id, MediaPlaybackState state){
        if(id != null) SERVERS.computeIfAbsent(server, ignored -> new HashMap<>()).put(id, new Sample(state, server.overworld().getGameTime()));
    }
    public static MediaPlaybackState state(MinecraftServer server, UUID id){
        var samples = SERVERS.get(server); var sample = samples == null ? null : samples.get(id);
        if(sample == null) return MediaPlaybackState.EMPTY;
        long age = server.overworld().getGameTime() - sample.tick();
        if(age < 0 || age > 40){ samples.remove(id); return MediaPlaybackState.EMPTY; }
        return sample.state();
    }
    private record Sample(MediaPlaybackState state, long tick){}
}
