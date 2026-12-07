package com.rieno.gadgetsandgizmos.lib.sound;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

// Register room ambience without loading client audio classes from a block entity.
public final class AmbientSoundSources{
    private static final Set<Source> SOURCES = Collections.newSetFromMap(new WeakHashMap<>());
    private AmbientSoundSources(){}

    public interface Source{
        default float ambientSoundRange(){ return 24; }
        Snapshot ambientSoundSnapshot();
    }

    // Silent snapshots still identify all members, avoiding repeated topology walks in one cluster.
    public record Snapshot(SoundEvent sound, List<BlockPos> members, AABB bounds, float range, float volume){
        public Snapshot{ members = members.stream().map(BlockPos::immutable).toList(); }
    }

    public static synchronized void track(Source source){ SOURCES.add(source); }
    public static synchronized List<Source> loaded(Level level){
        return SOURCES.stream().filter(source -> source instanceof BlockEntity owner && owner.getLevel() == level
                && !owner.isRemoved() && level.isLoaded(owner.getBlockPos()) && level.getBlockEntity(owner.getBlockPos()) == owner).toList();
    }
}
