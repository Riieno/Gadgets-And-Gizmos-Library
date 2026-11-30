package com.rieno.gadgetsandgizmos.lib.tutorial;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.UUID;

// Use the overworld's saved identity across reconnects and dimension changes
public final class TutorialWorldIdentity extends SavedData{
    private static final Factory<TutorialWorldIdentity> FACTORY = new Factory<>(TutorialWorldIdentity::create, TutorialWorldIdentity::load);
    private final UUID id;

    private TutorialWorldIdentity(UUID id){ this.id = id; }
    private static TutorialWorldIdentity create(){
        var data = new TutorialWorldIdentity(UUID.randomUUID()); data.setDirty(); return data;
    }
    public static UUID get(MinecraftServer server, String owner){
        if(owner == null || !owner.matches("[a-z0-9_.-]+")) throw new IllegalArgumentException("Tutorial owner must be a mod namespace");
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, owner + "_guided_tutorial_world").id;
    }
    static TutorialWorldIdentity load(CompoundTag tag, HolderLookup.Provider provider){
        return tag.hasUUID("Id") ? new TutorialWorldIdentity(tag.getUUID("Id")) : create();
    }
    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider){ tag.putUUID("Id", id); return tag; }
}
