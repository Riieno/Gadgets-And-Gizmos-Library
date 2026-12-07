package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.client.sound.FollowingSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

// Refresh channel properties which vanilla only applies when a sound first starts
@Mixin(SoundEngine.class)
public abstract class FollowingSoundEngineMixin{
    @Shadow @Final private Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel;

    @Inject(method = "tickNonPaused", at = @At("TAIL"))
    private void gadgetsngizmos$updateFollowingSounds(CallbackInfo ci){
        instanceToChannel.forEach((sound, handle) -> {
            if(!(sound instanceof FollowingSoundInstance)) return;
            boolean loop = sound.isLooping() && !sound.getSound().shouldStream();
            float distance = Math.max(sound.getVolume(), 1) * sound.getSound().getAttenuationDistance();
            handle.execute(channel -> {
                channel.setLooping(loop);
                channel.linearAttenuation(distance);
            });
        });
    }
}
