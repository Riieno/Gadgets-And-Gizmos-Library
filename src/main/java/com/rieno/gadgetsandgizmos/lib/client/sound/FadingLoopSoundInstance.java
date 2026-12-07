package com.rieno.gadgetsandgizmos.lib.client.sound;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

// Follow one source and fade through power changes without restarting the loop.
public class FadingLoopSoundInstance extends AbstractTickableSoundInstance{
    private final Supplier<Vec3> position;
    private final DoubleSupplier targetVolume;
    private final SoundVolumeEnvelope envelope = new SoundVolumeEnvelope();
    private boolean released;

    public FadingLoopSoundInstance(SoundEvent sound, SoundSource source, float pitch,
                                  Supplier<Vec3> position, DoubleSupplier targetVolume){
        super(sound,source,RandomSource.create());
        this.position = position; this.targetVolume = targetVolume;
        this.pitch = pitch; looping = true; delay = 0; volume = .001F;
        updatePosition();
    }

    private boolean updatePosition(){
        Vec3 pos = position.get();
        if(pos == null || !Double.isFinite(pos.x+pos.y+pos.z)){ stop(); return false; }
        x = pos.x; y = pos.y; z = pos.z;
        return true;
    }

    @Override public void tick(){
        if(!updatePosition()) return;
        float target = released ? 0 : (float)targetVolume.getAsDouble();
        if(!Float.isFinite(target)) target = 0;
        volume = envelope.update(target,.18F,.12F);
        if(target <= 0 && volume == 0) stop();
    }

    public void requestStop(){ released = true; }
    public void stopImmediately(){ stop(); }
    @Override public boolean canStartSilent(){ return true; }
}
