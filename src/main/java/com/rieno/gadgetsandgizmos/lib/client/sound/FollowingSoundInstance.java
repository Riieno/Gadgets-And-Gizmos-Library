package com.rieno.gadgetsandgizmos.lib.client.sound;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.rieno.gadgetsandgizmos.lib.physics.SableLevelApi;
import com.rieno.gadgetsandgizmos.lib.physics.SableTransformApi;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

// Follow a live world position for both one-shot and looping sounds
public final class FollowingSoundInstance extends AbstractTickableSoundInstance{
    private Supplier<Vec3> position;
    private volatile boolean repeat;

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        PRELOAD / SETUP
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // A missing position ends playback when its source is no longer available
    public FollowingSoundInstance(SoundEvent sound, SoundSource source, float volume, float pitch,
            boolean loop, Vec3 initialPosition, Supplier<Vec3> position){
        super(sound, source, RandomSource.create());
        this.position = Objects.requireNonNull(position);
        update(volume, pitch, loop);
        delay = 0;
        updatePosition(Objects.requireNonNull(initialPosition));
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           FUNCTIONS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Resolve translation and rotation from the same local point throughout playback
    public static FollowingSoundInstance onSubLevel(SoundEvent sound, SoundSource source, float volume,
            float pitch, boolean loop, ClientLevel level, UUID subLevelId, Vec3 localPosition, Vec3 initialPosition){
        return new FollowingSoundInstance(sound, source, volume, pitch, loop, initialPosition,
                subLevelPosition(level, subLevelId, localPosition, initialPosition));
    }

    // Replace a moving source without interrupting its playback
    public void followSubLevel(ClientLevel level, UUID subLevelId, Vec3 localPosition, Vec3 initialPosition){
        follow(initialPosition, subLevelPosition(level, subLevelId, localPosition, initialPosition));
    }

    public void follow(Vec3 initialPosition, Supplier<Vec3> position){
        this.position = Objects.requireNonNull(position);
        updatePosition(Objects.requireNonNull(initialPosition));
    }

    public void update(float volume, float pitch, boolean loop){
        this.volume = Float.isFinite(volume) ? Math.clamp(volume, 0, 16) : 1;
        this.pitch = Float.isFinite(pitch) ? Math.clamp(pitch, .01F, 4) : 1;
        looping = loop;
        repeat = loop;
    }

    @Override public boolean canStartSilent(){ return true; }

    @Override public java.util.concurrent.CompletableFuture<net.minecraft.client.sounds.AudioStream> getStream(
            net.minecraft.client.sounds.SoundBufferLibrary buffers, net.minecraft.client.resources.sounds.Sound sound, boolean loop){
        return buffers.getStream(sound.getPath(), false).thenApply(stream ->
                new LiveLoopingAudioStream(stream, () -> buffers.getStream(sound.getPath(), false), () -> repeat));
    }

    private static Supplier<Vec3> subLevelPosition(ClientLevel level, UUID subLevelId, Vec3 localPosition, Vec3 initialPosition){
        Objects.requireNonNull(level);
        Objects.requireNonNull(subLevelId);
        Objects.requireNonNull(localPosition);
        return new Supplier<>(){
            private boolean resolved;
            private int pendingTicks;

            @Override public Vec3 get(){
                if(Minecraft.getInstance().level != level) return null;
                SubLevel subLevel = SableLevelApi.subLevel(level, subLevelId);
                if(subLevel == null || subLevel.isRemoved()){
                    // Sound packets can arrive before the first client SubLevel snapshot
                    return !resolved && ++pendingTicks <= 20 ? initialPosition : null;
                }
                resolved = true;
                return SableTransformApi.projectOut(level, SableTransformApi.toWorldPosition(subLevel, localPosition));
            }
        };
    }

    // Update only the source position so playback and loop timing remain continuous
    @Override public void tick(){
        Vec3 next = position.get();
        if(next == null || !Double.isFinite(next.x) || !Double.isFinite(next.y) || !Double.isFinite(next.z)){
            stop();
            return;
        }
        updatePosition(next);
    }

    // Apply one world position to the audio source
    private void updatePosition(Vec3 pos){
        x = pos.x;
        y = pos.y;
        z = pos.z;
    }
}
