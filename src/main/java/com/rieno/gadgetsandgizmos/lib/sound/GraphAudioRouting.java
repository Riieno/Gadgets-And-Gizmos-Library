package com.rieno.gadgetsandgizmos.lib.sound;

import com.rieno.gadgetsandgizmos.lib.device.WirelessDevices;
import com.rieno.gadgetsandgizmos.lib.graph.GraphSoundPlayback;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import java.util.*;

// Route each graph playback handle to a validated selection of currently bound devices.
public final class GraphAudioRouting{
    public static final String TARGETS = "AudioTargets";
    private final Map<String, Map<UUID, WirelessAudioOutput>> playing = new HashMap<>();
    private final Map<String, GraphSoundPlayback.Settings> controls = new HashMap<>();
    public static boolean includesHost(CompoundTag data){
        return !data.contains(TARGETS) || data.getList(TARGETS, Tag.TAG_STRING).stream().anyMatch(tag -> tag.getAsString().equals("acc"));
    }
    public void send(MinecraftServer server, String host, String nodeId, CompoundTag data, GraphSoundPlayback.Settings settings, boolean updateOnly){
        var devices = WirelessDevices.get(server); var selected = new HashSet<String>();
        data.getList(TARGETS, Tag.TAG_STRING).forEach(tag -> selected.add(tag.getAsString()));
        var next = new LinkedHashMap<UUID, WirelessAudioOutput>();
        for(var device : devices.forHost(host)){
            if(selected.contains(device.id().toString()) && devices.loaded(device.id()) instanceof WirelessAudioOutput output) next.put(device.id(), output);
        }
        var previous = playing.getOrDefault(nodeId, Map.of()); boolean changed = !settings.equals(controls.put(nodeId, settings));
        String playback = host + ":" + nodeId;
        previous.forEach((id, output) -> { if(next.get(id) != output) output.play(playback, settings, true, false); });
        next.forEach((id, output) -> {
            boolean fresh = previous.get(id) != output;
            if(!updateOnly || fresh && settings.loop()) output.play(playback, settings, false, false);
            else if(changed && !fresh) output.play(playback, settings, false, true);
        });
        playing.put(nodeId, next);
    }
    public void stop(String host, String nodeId){
        var outputs = playing.remove(nodeId); var settings = controls.remove(nodeId);
        if(outputs != null && settings != null) outputs.values().forEach(output -> output.play(host + ":" + nodeId, settings, true, false));
    }
}
