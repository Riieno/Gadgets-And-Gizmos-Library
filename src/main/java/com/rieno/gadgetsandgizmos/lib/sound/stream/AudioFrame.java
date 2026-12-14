package com.rieno.gadgetsandgizmos.lib.sound.stream;

import java.util.ArrayList;
import java.util.List;

// One immutable 20 ms frame, shared by every sink of a playback.
public record AudioFrame(byte[] pcm){
    public static final int SAMPLE_RATE = 48000, SAMPLES = 960, BYTES = SAMPLES * 2;
    public AudioFrame{
        if(pcm.length != BYTES) throw new IllegalArgumentException("Expected " + BYTES + " PCM bytes");
        pcm = pcm.clone();
    }
    @Override public byte[] pcm(){ return pcm.clone(); }
    // CC:Tweaked's playAudio takes signed 8-bit, mono, 48 kHz samples.
    public List<Integer> speakerSamples(){
        var samples = new ArrayList<Integer>(SAMPLES);
        for(int i = 1; i < pcm.length; i += 2) samples.add((int)pcm[i]);
        return List.copyOf(samples);
    }
}
