package com.rieno.gadgetsandgizmos.lib.physics;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.UUID;

// Retain physics-owned tracking points behind a neutral persistence contract
public final class BlockTracking{
    private static final Provider VANILLA = new Provider(){};
    private static volatile Provider provider = VANILLA;
    private static ResourceLocation owner;

    private BlockTracking(){}

    public static synchronized void register(ResourceLocation id, Provider value){
        Objects.requireNonNull(id); Objects.requireNonNull(value);
        if(provider != VANILLA) throw new IllegalStateException("Block tracking is already supplied by " + owner);
        owner = id; provider = value;
    }
    public static boolean isAvailable(){ return provider != VANILLA; }
    public static @Nullable Point read(ServerLevel level, UUID id){ return provider.read(level, id); }
    public static void write(ServerLevel level, UUID id, Point point){ provider.write(level, id, point); }
    public static void remove(ServerLevel level, UUID id){ provider.remove(level, id); }

    public record Point(@Nullable UUID scope, Vec3 point, @Nullable Vec3 fallback){
        public Point{ Objects.requireNonNull(point); }
        public boolean inSubLevel(){ return scope != null; }
    }
    public interface Provider{
        default @Nullable Point read(ServerLevel level, UUID id){ return null; }
        default void write(ServerLevel level, UUID id, Point point){}
        default void remove(ServerLevel level, UUID id){}
    }
}
