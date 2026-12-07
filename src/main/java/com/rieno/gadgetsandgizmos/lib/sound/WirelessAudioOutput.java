package com.rieno.gadgetsandgizmos.lib.sound;

import com.rieno.gadgetsandgizmos.lib.graph.GraphSoundPlayback;

public interface WirelessAudioOutput{
    void play(String playbackId, GraphSoundPlayback.Settings settings, boolean stop, boolean updateOnly);
}
