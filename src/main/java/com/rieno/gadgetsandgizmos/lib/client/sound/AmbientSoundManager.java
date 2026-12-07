package com.rieno.gadgetsandgizmos.lib.client.sound;

import com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces;
import com.rieno.gadgetsandgizmos.lib.sound.AmbientSoundSources;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// One listener-relative loop per ambience event, independent of cluster count and render visibility.
public final class AmbientSoundManager{
    private record Sample(BlockEntity owner, AmbientSoundSources.Snapshot snapshot){}
    private static final class Playing{
        float volume;
        long created;
        FadingLoopSoundInstance sound;
    }
    private static final Map<SoundEvent,Playing> PLAYING = new HashMap<>();
    private static List<Sample> samples = List.of();
    private static ClientLevel world;
    private static int refresh;
    private AmbientSoundManager(){}

    public static void clear(){
        for(var state : PLAYING.values()) state.sound.stopImmediately();
        PLAYING.clear(); samples = List.of(); world = null; refresh = 0;
    }

    public static void tick(){
        var minecraft = Minecraft.getInstance();
        if(world != minecraft.level){ clear(); world = minecraft.level; }
        if(world == null || minecraft.player == null || minecraft.isPaused()) return;
        Vec3 listener = minecraft.gameRenderer.getMainCamera().getPosition();
        if(refresh-- <= 0){ samples = collect(listener); refresh = 9; }
        Map<SoundEvent,List<AmbientSoundMix.Zone>> zones = new HashMap<>();
        for(var sample : samples){
            var owner = sample.owner();
            var snapshot = sample.snapshot();
            if(owner.isRemoved() || !world.isLoaded(owner.getBlockPos()) || world.getBlockEntity(owner.getBlockPos()) != owner
                    || snapshot.volume() <= 0) continue;
            zones.computeIfAbsent(snapshot.sound(),ignored -> new ArrayList<>()).add(new AmbientSoundMix.Zone(
                    worldBounds(owner,snapshot.bounds()),snapshot.range(),snapshot.volume()));
        }
        for(var state : PLAYING.values()) state.volume = 0;
        for(var entry : zones.entrySet()){
            float volume = AmbientSoundMix.volume(listener,entry.getValue());
            if(volume <= 0) continue;
            var state = PLAYING.get(entry.getKey());
            if(state == null || state.sound.isStopped()){
                state = new Playing(); state.created = world.getGameTime();
                var live = state;
                ClientLevel level = world;
                state.sound = new RoomLoop(entry.getKey(),() -> live.volume,level);
                PLAYING.put(entry.getKey(),state);
                minecraft.getSoundManager().queueTickingSound(state.sound);
            }
            state.volume = volume;
        }
        PLAYING.values().removeIf(state -> {
            boolean finished = state.sound.isStopped()
                    || world.getGameTime()-state.created > 35 && !minecraft.getSoundManager().isActive(state.sound);
            if(finished) state.sound.stopImmediately();
            return finished;
        });
    }

    private static List<Sample> collect(Vec3 listener){
        var result = new ArrayList<Sample>();
        Map<UUID,Set<BlockPos>> covered = new HashMap<>();
        for(var source : AmbientSoundSources.loaded(world)){
            var owner = (BlockEntity)source;
            var visited = covered.computeIfAbsent(WorldSpaces.containingId(owner),ignored -> new HashSet<>());
            if(visited.contains(owner.getBlockPos())) continue;
            double range = source.ambientSoundRange()+2;
            if(WorldSpaces.toWorldPosition(owner,owner.getBlockPos().getCenter()).distanceToSqr(listener) > range*range) continue;
            var snapshot = source.ambientSoundSnapshot();
            visited.addAll(snapshot.members());
            result.add(new Sample(owner,snapshot));
        }
        return List.copyOf(result);
    }

    private static AABB worldBounds(BlockEntity owner, AABB bounds){
        AABB result = null;
        for(int corner=0;corner<8;corner++){
            Vec3 point = WorldSpaces.toWorldPosition(owner,new Vec3((corner&1)==0 ? bounds.minX : bounds.maxX,
                    (corner&2)==0 ? bounds.minY : bounds.maxY,(corner&4)==0 ? bounds.minZ : bounds.maxZ));
            var cell = new AABB(point,point);
            result = result == null ? cell : result.minmax(cell);
        }
        return result;
    }

    private static final class RoomLoop extends FadingLoopSoundInstance{
        RoomLoop(SoundEvent sound, java.util.function.DoubleSupplier volume, ClientLevel level){
            super(sound,SoundSource.AMBIENT,1,() -> Minecraft.getInstance().level == level ? Vec3.ZERO : null,volume);
            relative = true; attenuation = SoundInstance.Attenuation.NONE;
        }
    }
}
