package com.rieno.gadgetsandgizmos.lib.physics;

import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;

// Renew an emitter each server tick; unloaded or inactive sources expire without retaining their owners
public final class SubLevelGravityEmitters{
    private static final Map<Level, Map<Object, Emission>> EMITTERS = new WeakHashMap<>();
    private static final Map<Level, Map<Object, Control>> CONTROLS = new WeakHashMap<>();
    private SubLevelGravityEmitters(){}

    public static void publish(Object owner, SubLevel body, Vec3 localUp){
        if(body == null || body.isRemoved() || body.getLevel().isClientSide) return;
        SubLevelGravityApi.installEntityTicks();
        var frame = new SubLevelGravityApi.Frame(body.getUniqueId(), localUp == null ? new Vec3(0, 1, 0) : localUp);
        EMITTERS.computeIfAbsent(body.getLevel(), level -> new WeakHashMap<>())
                .put(Objects.requireNonNull(owner), new Emission(frame, body.getLevel().getGameTime()));
    }
    public static void remove(Object owner, Level level){
        var sources = EMITTERS.get(level);
        if(sources != null) sources.remove(owner);
    }
    // Renew ship-local controls while the owning controller is running; stopped graphs expire automatically
    public static void control(Object owner, SubLevel body, Direction down, boolean active){
        if(body == null || body.isRemoved() || body.getLevel().isClientSide) return;
        long priority = owner instanceof BlockEntity block ? block.getBlockPos().asLong() : Integer.toUnsignedLong(System.identityHashCode(owner));
        CONTROLS.computeIfAbsent(body.getLevel(), level -> new WeakHashMap<>()).put(Objects.requireNonNull(owner),
                new Control(body.getUniqueId(), Objects.requireNonNull(down), active, body.getLevel().getGameTime(), priority));
    }
    // Keep an executed command alive without sampling or changing its inputs
    public static boolean renewControl(Object owner, SubLevel body){
        if(body == null || body.isRemoved() || body.getLevel().isClientSide) return false;
        var controls = CONTROLS.get(body.getLevel());
        var control = controls == null ? null : controls.get(owner);
        if(control == null || !control.body.equals(body.getUniqueId())) return false;
        long now = body.getLevel().getGameTime();
        if(now < control.tick || now - control.tick > 2){ controls.remove(owner); return false; }
        controls.put(owner, new Control(control.body, control.down, control.active, now, control.priority));
        return true;
    }
    public static void releaseControl(Object owner, Level level){
        var controls = CONTROLS.get(level);
        if(controls != null) controls.remove(owner);
    }
    private static Control control(SubLevel body){
        var controls = CONTROLS.get(body.getLevel());
        if(controls == null) return null;
        long now = body.getLevel().getGameTime();
        controls.values().removeIf(control -> now < control.tick || now - control.tick > 2);
        return controls.values().stream().filter(control -> control.body.equals(body.getUniqueId()))
                .min(Comparator.comparingLong(Control::priority)).orElse(null);
    }
    public static boolean enabled(SubLevel body){
        var control = control(body);
        return control == null || control.active;
    }
    public static boolean active(SubLevel body){
        if(body == null || body.isRemoved() || !enabled(body)) return false;
        var sources = EMITTERS.get(body.getLevel());
        long now = body.getLevel().getGameTime();
        return sources != null && sources.values().stream().anyMatch(source -> source.frame.subLevelId().equals(body.getUniqueId())
                && now >= source.tick && now - source.tick <= 1);
    }

    static SubLevelGravityApi.Frame resolve(Entity entity){
        var sources = EMITTERS.get(entity.level());
        if(sources == null) return null;
        long now = entity.level().getGameTime();
        sources.values().removeIf(source -> now < source.tick || now - source.tick > 1);
        Vec3 feet = entity.position(), eye = entity.getEyePosition();
        var tracking = SableLevelApi.tracking(entity);
        var emissions = new ArrayList<>(sources.values());
        emissions.sort(Comparator.comparing(source -> source.frame.subLevelId()));
        for(var emission : emissions){
            var frame = emission.frame;
            var body = SableLevelApi.subLevel(entity.level(), frame.subLevelId());
            if(body == null || body.isRemoved()) continue;
            var control = control(body);
            if(control != null){
                if(!control.active) continue;
                var down = control.down.getNormal();
                frame = new SubLevelGravityApi.Frame(body.getUniqueId(), new Vec3(-down.getX(), -down.getY(), -down.getZ()));
            }
            if(body == tracking && entity.onGround() || SableSubLevelHullApi.contains(body, eye)
                    || SableSubLevelHullApi.contains(body, feet.lerp(eye, .5))
                    || SubLevelGravityApi.supported(entity, body, feet, frame.localUp(), 3)) return frame;
        }
        return null;
    }
    private record Control(java.util.UUID body, Direction down, boolean active, long tick, long priority){}
    private record Emission(SubLevelGravityApi.Frame frame, long tick){}
}
