package com.rieno.gadgetsandgizmos.lib.client.sound;

import com.rieno.gadgetsandgizmos.lib.compat.OptionalSubscriber;
import com.rieno.gadgetsandgizmos.lib.network.StreamingAudioPayload;
import com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces;
import com.rieno.gadgetsandgizmos.lib.sound.stream.AudioFrame;
import com.rieno.gadgetsandgizmos.lib.sound.stream.PcmStreamBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import javax.sound.sampled.AudioFormat;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@OptionalSubscriber(modid = "gadgetsngizmos", value = Dist.CLIENT)
public final class StreamingAudioClient{
    private static final Map<UUID, StreamSound> ACTIVE = new HashMap<>();
    private static long tick;
    private StreamingAudioClient(){}
    public static void handle(StreamingAudioPayload payload){
        var minecraft = Minecraft.getInstance(); var level = minecraft.level;
        if(level == null || !level.dimension().location().equals(payload.dimension())) return;
        StreamSound sound = ACTIVE.get(payload.id());
        if(payload.action() == StreamingAudioPayload.Action.STOP){ if(sound != null){ sound.cancel(); ACTIVE.remove(payload.id()); } return; }
        if(payload.action() == StreamingAudioPayload.Action.END){ if(sound != null){ sound.buffer.finish(); sound.ended = true; } return; }
        if(sound == null){
            if(ACTIVE.size() >= 32) return;
            sound = new StreamSound(level, payload); ACTIVE.put(payload.id(), sound);
        }
        if(payload.sequence() <= sound.sequence) return;
        sound.sequence = payload.sequence(); sound.seen = tick; sound.latest = payload;
        if(!sound.buffer.offer(payload.pcm())){ sound.cancel(); ACTIVE.remove(payload.id()); }
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        var minecraft = Minecraft.getInstance(); tick++;
        ACTIVE.values().removeIf(sound -> {
            if(sound.level != minecraft.level || tick - sound.seen > 200 || sound.started && !minecraft.getSoundManager().isActive(sound)){
                sound.cancel(); return true;
            }
            if(!sound.started && (sound.buffer.available() >= AudioFrame.BYTES * 5 || sound.ended)){
                sound.started = true; minecraft.getSoundManager().play(sound);
            }
            return false;
        });
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event){ clear(); }
    public static void clear(){ ACTIVE.values().forEach(StreamSound::cancel); ACTIVE.clear(); }
    private static final class StreamSound extends AbstractTickableSoundInstance{
        final ClientLevel level;
        final PcmStreamBuffer buffer = new PcmStreamBuffer(100);
        StreamingAudioPayload latest;
        long sequence = -1, seen = tick;
        boolean started, ended;
        StreamSound(ClientLevel level, StreamingAudioPayload payload){
            // Resolve a registered event but supply our own stream instead of opening its resource.
            super(net.minecraft.sounds.SoundEvent.createVariableRangeEvent(ResourceLocation.withDefaultNamespace("block.note_block.harp")), SoundSource.BLOCKS, RandomSource.create());
            this.level = level; latest = payload; position(payload.world()); volume = payload.volume(); pitch = 1;
        }
        void position(Vec3 pos){ x = pos.x; y = pos.y; z = pos.z; }
        void cancel(){ stop(); buffer.close(); Minecraft.getInstance().getSoundManager().stop(this); }
        @Override public boolean canStartSilent(){ return true; }
        @Override public WeighedSoundEvents resolve(SoundManager manager){
            var event = super.resolve(manager);
            if(sound != SoundManager.EMPTY_SOUND)
                sound = new Sound(sound.getLocation(), sound.getVolume(), sound.getPitch(), sound.getWeight(), sound.getType(), true, false,
                        Math.max(32, (int)(latest.volume() * 16)));
            return event;
        }
        @Override public void tick(){
            if(Minecraft.getInstance().level != level){ cancel(); return; }
            Vec3 position = latest.world();
            if(latest.scope() != null){
                var target = WorldSpaces.targetLevel(level, latest.scope());
                if(target != null) position = WorldSpaces.toWorldPosition(target, BlockPos.containing(latest.local()), latest.local());
            }
            position(position);
        }
        @Override public CompletableFuture<AudioStream> getStream(SoundBufferLibrary library, Sound sound, boolean loop){
            return CompletableFuture.completedFuture(new AudioStream(){
                @Override public AudioFormat getFormat(){ return new AudioFormat(AudioFrame.SAMPLE_RATE, 16, 1, true, false); }
                @Override public ByteBuffer read(int bytes){
                    byte[] pcm = buffer.read(bytes);
                    return pcm == null ? null : ByteBuffer.allocateDirect(pcm.length).put(pcm).flip();
                }
                @Override public void close(){ buffer.close(); }
            });
        }
    }
}
