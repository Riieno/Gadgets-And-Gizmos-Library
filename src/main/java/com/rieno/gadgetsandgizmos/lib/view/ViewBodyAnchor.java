package com.rieno.gadgetsandgizmos.lib.view;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import java.util.function.Function;
import java.util.function.Supplier;

// Retain a stationary vanilla origin or an installed moving-space anchor
public final class ViewBodyAnchor{
    private static final Function<Entity,Supplier<Vec3>> VANILLA = entity -> { Vec3 pos = entity.position(); return () -> pos; };
    private static volatile Function<Entity,Supplier<Vec3>> provider = VANILLA;
    private final Supplier<Vec3> position;
    public ViewBodyAnchor(Entity entity){ position = provider.apply(entity); }
    public Vec3 position(){ return position.get(); }
    public static synchronized void register(Function<Entity,Supplier<Vec3>> val){
        java.util.Objects.requireNonNull(val, "provider");
        if(provider != VANILLA && provider != val) throw new IllegalStateException("A view anchor provider is already registered");
        provider = val;
    }
}
