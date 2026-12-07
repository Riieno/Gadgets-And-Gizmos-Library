package com.rieno.gadgetsandgizmos.lib.client.sound;

// Smooth throttle changes and retain a silent tail until playback can finish.
public final class SoundVolumeEnvelope{
    private float volume;
    public float volume(){ return volume; }
    public float update(float target, float rise, float fall){
        target = Float.isFinite(target) ? Math.max(0,target) : 0;
        float response = Math.clamp(target > volume ? rise : fall,0,1);
        volume += (target-volume)*response;
        if(target == 0 && volume < .001F) volume = 0;
        return volume;
    }
}
