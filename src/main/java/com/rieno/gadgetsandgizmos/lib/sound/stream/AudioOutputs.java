package com.rieno.gadgetsandgizmos.lib.sound.stream;

import com.rieno.gadgetsandgizmos.lib.network.StreamingAudioPayload;
import com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import java.lang.ref.WeakReference;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

// Resolve and authorize targets before creating an output. These factories do not discover or claim devices.
public final class AudioOutputs{
    private AudioOutputs(){}
    public static AudioOutput at(BlockEntity block, float volume){
        ServerLevel level = WorldSpaces.root(block.getLevel());
        if(level == null) throw new IllegalArgumentException("Expected a server block entity");
        var weak = new WeakReference<>(block);
        Vec3 local = block.getBlockPos().getCenter();
        return new SpatialOutput(level, () -> {
            var current = weak.get(); return current == null ? null : WorldSpaces.toWorldPosition(current, local);
        }, () -> WorldSpaces.isBlockEntityLoaded(weak.get()), WorldSpaces.containingId(block), local, volume);
    }
    public static AudioOutput at(ServerLevel level, Supplier<Vec3> position, BooleanSupplier loaded, float volume){
        return new SpatialOutput(level, position, loaded, null, null, volume);
    }
    private static final class SpatialOutput implements AudioOutput{
        private final UUID id = UUID.randomUUID(), scope;
        private final ServerLevel level;
        private final Supplier<Vec3> position;
        private final BooleanSupplier loaded;
        private final Vec3 local;
        private final float volume;
        private Set<UUID> listeners = new HashSet<>();
        private long sequence;
        private boolean closed;
        private Vec3 last = Vec3.ZERO;
        SpatialOutput(ServerLevel level, Supplier<Vec3> position, BooleanSupplier loaded, UUID scope, Vec3 local, float volume){
            if(!Float.isFinite(volume) || volume < 0 || volume > 16)
                throw new IllegalArgumentException("Expected volume 0 to 16");
            this.level = java.util.Objects.requireNonNull(level); this.position = java.util.Objects.requireNonNull(position);
            this.loaded = java.util.Objects.requireNonNull(loaded); this.scope = scope; this.local = local; this.volume = volume;
        }
        @Override public boolean available(){ return level.getServer().isRunning() && loaded.getAsBoolean(); }
        @Override public boolean offer(AudioFrame frame){
            if(closed || !available()) return false;
            Vec3 pos = position.get(); if(pos == null) throw new IllegalStateException("Audio output position is unavailable");
            last = pos;
            double range = Math.max(32, volume * 16), squared = range * range;
            var next = new HashSet<UUID>();
            for(ServerPlayer player : level.players()){
                UUID listener = player.getUUID();
                if(player.position().distanceToSqr(pos) <= squared){
                    next.add(listener); send(player, StreamingAudioPayload.Action.DATA, frame.pcm());
                }else if(listeners.contains(listener)) send(player, StreamingAudioPayload.Action.STOP, new byte[0]);
            }
            listeners = next; sequence++;
            return true;
        }
        private void send(ServerPlayer player, StreamingAudioPayload.Action action, byte[] pcm){
            PacketDistributor.sendToPlayer(player, new StreamingAudioPayload(id, level.dimension().location(), scope,
                    local == null ? last : local, last, volume, sequence, action, pcm));
        }
        @Override public boolean finish(){ terminate(StreamingAudioPayload.Action.END); return true; }
        @Override public void close(){ terminate(StreamingAudioPayload.Action.STOP); }
        private void terminate(StreamingAudioPayload.Action action){
            if(closed) return; closed = true;
            for(UUID listener : listeners){
                var player = level.getServer().getPlayerList().getPlayer(listener);
                if(player != null) send(player, action, new byte[0]);
            }
            listeners.clear();
        }
    }
}
