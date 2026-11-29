package com.rieno.gadgetsandgizmos.lib.view;

import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import java.util.Objects;
import java.util.function.BiFunction;

// Keep world-mounted lenses functional when no moving-space integration is installed
public final class ViewTransforms{
    public interface Provider{
        Quaterniond orientation(BlockEntity be, Quaterniondc local, float partialTick);
        Vec3 position(BlockEntity be, Vec3 local, float partialTick);
        default Vec3 localPosition(net.minecraft.world.level.Level level, java.util.UUID scope, Vec3 world){ return world; }
        default ViewPose entityPose(net.minecraft.world.entity.Entity entity, float tick){
            var orientation = new Quaterniond().rotationYXZ(Math.toRadians(180 - entity.getViewYRot(tick)),
                    Math.toRadians(-entity.getViewXRot(tick)), 0);
            return new ViewPose(com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces.toWorldPosition(entity, entity.getEyePosition(tick)), orientation, 70);
        }
        default void clientPoses(BiFunction<?, Float, ?> poses){}
    }
    private static final Provider VANILLA = new Provider(){
        @Override public Quaterniond orientation(BlockEntity be, Quaterniondc local, float tick){ return new Quaterniond(local); }
        @Override public Vec3 position(BlockEntity be, Vec3 local, float tick){ return local; }
    };
    private static volatile Provider provider = VANILLA;
    private static BiFunction<?, Float, ?> clientPoses;
    private ViewTransforms(){}
    public static synchronized void register(Provider val){
        Objects.requireNonNull(val, "provider");
        if(provider != VANILLA && provider != val) throw new IllegalStateException("A view transform provider is already registered");
        provider = val;
        if(clientPoses != null) val.clientPoses(clientPoses);
    }
    // Retain the erased client interpolation API without exposing a native physics type
    public static synchronized void registerClientPoses(BiFunction<?, Float, ?> poses){
        clientPoses = Objects.requireNonNull(poses, "poses");
        provider.clientPoses(poses);
    }
    public static ViewPose entityPose(net.minecraft.world.entity.Entity entity, float tick){ return provider.entityPose(entity, tick); }
    public static Vec3 localPosition(net.minecraft.world.level.Level level, java.util.UUID scope, Vec3 world){ return provider.localPosition(level, scope, world); }
    public static Quaterniond orientation(BlockEntity be, Quaterniondc local, float tick){ return provider.orientation(be, local, tick); }
    public static Vec3 position(BlockEntity be, Vec3 local, float tick){ return provider.position(be, local, tick); }
}
