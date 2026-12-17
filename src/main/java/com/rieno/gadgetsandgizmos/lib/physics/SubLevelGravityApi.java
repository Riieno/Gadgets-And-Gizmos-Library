package com.rieno.gadgetsandgizmos.lib.physics;

import com.rieno.gadgetsandgizmos.lib.geometry.OrientationTransition;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

// Supply equipment-independent gravity frames to Sable's oriented entity integration
public final class SubLevelGravityApi{
    public static final int TRANSITION_TICKS = 8;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Map<ResourceLocation, Provider> PROVIDERS = new LinkedHashMap<>();
    private static volatile List<Provider> providers = List.of();
    private static boolean entityTicksInstalled;

    private SubLevelGravityApi(){}

    // Register under the consuming mod's namespace; a null local-up result uses the body's normal up
    public static synchronized void register(ResourceLocation id, Predicate<Player> enabled,
            Function<SubLevel, @Nullable Vec3> localUp){
        register(id, enabled, localUp, (player, body) -> true);
    }

    // Reject individual source bodies before considering their hull, support or tracking state
    public static synchronized void register(ResourceLocation id, Predicate<Player> enabled,
            Function<SubLevel, @Nullable Vec3> localUp, BiPredicate<Player, SubLevel> accepts){
        installEntityTicks();
        Objects.requireNonNull(id, "id");
        if(PROVIDERS.containsKey(id)) throw new IllegalStateException("Gravity provider already registered: " + id);
        PROVIDERS.put(id, new Provider(Objects.requireNonNull(enabled), Objects.requireNonNull(localUp), Objects.requireNonNull(accepts)));
        providers = List.copyOf(PROVIDERS.values());
    }

    public static synchronized void unregister(ResourceLocation id){
        PROVIDERS.remove(id);
        providers = List.copyOf(PROVIDERS.values());
    }

    // NeoForge also ticks entities whose overrides omit Entity.baseTick, including falling blocks
    static synchronized void installEntityTicks(){
        if(entityTicksInstalled) return;
        entityTicksInstalled = true;
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(SubLevelGravityApi::entityTick);
    }
    private static void entityTick(net.neoforged.neoforge.event.tick.EntityTickEvent.Pre event){
        if(!(event.getEntity() instanceof Player)) tick(event.getEntity());
    }

    // A frame is authoritative on the server and synchronized atomically with entity data
    public record Frame(UUID subLevelId, Vec3 localUp){
        public Frame{
            Objects.requireNonNull(subLevelId, "subLevelId");
            if(!valid(localUp)) throw new IllegalArgumentException("Gravity up must be a finite nonzero direction");
            localUp = localUp.normalize();
        }
    }

    // Implemented by the library's entity mixin; callers should register providers instead of mutating frames
    public interface Access{
        @Nullable Frame gravityFrame();
        void gravityFrame(@Nullable Frame frame);
        Quaterniond lastGravityOrientation();
        default @Nullable OrientationTransition gravityTransition(){ return null; }
    }

    // Retain world-space momentum while resolving a new support body on the owning server thread
    public static void tick(Player player){ tick((Entity)player); }

    public static void tick(Entity player){
        if(!(player instanceof Access access)) return;
        Frame prev = access.gravityFrame();
        if(!player.level().isClientSide){
            Frame next = resolve(player);
            if(!Objects.equals(prev, next)){
                access.gravityFrame(next);
                player.resetFallDistance();
            }
        }
        Quaterniondc orientation = orientation(player, 1);
        if(orientation != null){
            SubLevel tracking = SableLevelApi.tracking(player);
            if(prev != null && prev.equals(access.gravityFrame()) && player.onGround()
                    && tracking != null && tracking.getUniqueId().equals(prev.subLevelId())){
                player.setDeltaMovement(supportVelocity(player.getDeltaMovement(), access.lastGravityOrientation(), orientation));
            }
            access.lastGravityOrientation().set(orientation);
        }
    }

    // Keep grounded downward velocity normal to a turning deck without rotating walking or jump momentum
    public static Vec3 supportVelocity(Vec3 velocity, Quaterniondc prev, Quaterniondc next){
        Vec3 oldUp = rotate(prev, UP, false), newUp = rotate(next, UP, false);
        double normal = Math.min(0, velocity.dot(oldUp));
        return velocity.add(newUp.subtract(oldUp).scale(normal));
    }

    // Body, camera, collision and movement share one transition around stationary feet.
    public static @Nullable Quaterniondc orientation(@Nullable Entity entity, float partialTicks){
        if(entity == null || entity.getEntityData() == null) return null;
        if(!(entity instanceof Access access)) return null;
        Entity player = entity;
        var transition = access.gravityTransition();
        if(!player.isAlive() || player.isSpectator() || player.isPassenger() || player instanceof LivingEntity living && living.isSleeping()){
            if(transition != null) transition.reset();
            return null;
        }
        Frame frame = access.gravityFrame();
        Quaterniondc target = null;
        if(frame != null){
            SubLevel body = SableLevelApi.subLevel(entity.level(), frame.subLevelId());
            if(body != null && !body.isRemoved()){
                Quaterniond pose = new Quaterniond(body.lastPose().orientation())
                        .slerp(body.logicalPose().orientation(), Math.clamp(partialTicks, 0, 1));
                target = frameOrientation(pose, frame.localUp());
            }
        }
        if(transition == null) return target;
        transition.update(target == null ? null : frame, target, entity.tickCount);
        Quaterniond eased = transition.sampleTick(entity.tickCount, partialTicks);
        return eased == null ? null : frameOrientation(eased, UP);
    }

    // Only the transformed up direction contributes; rotation around that direction is irrelevant
    public static Quaterniond frameOrientation(Quaterniondc bodyOrientation, Vec3 localUp){
        if(!valid(localUp)) throw new IllegalArgumentException("Gravity up must be a finite nonzero direction");
        Vector3d up = bodyOrientation.transform(new Vector3d(localUp.x, localUp.y, localUp.z).normalize());
        return new Quaterniond().rotationTo(0, 1, 0, up.x, up.y, up.z);
    }

    // Carry only the change in deck heading, expressed in degrees around the gravity-aligned player's up
    public static double headingChange(Quaterniondc prev, Quaterniondc next, Vec3 localUp){
        Quaterniond prevTilt = frameOrientation(prev, localUp), nextTilt = frameOrientation(next, localUp);
        Quaterniond relative = nextTilt.conjugate().mul(next).mul(new Quaterniond(prev).conjugate()).mul(prevTilt);
        return -Math.toDegrees(Math.IEEEremainder(2 * Math.atan2(relative.y, relative.w), Math.PI * 2));
    }

    // Sample the same yaw-free tilt using a caller's render or interaction poses
    public static @Nullable Quaterniondc orientation(@Nullable Entity entity, float partialTicks,
            Function<SubLevel, Pose3dc> poses){
        Quaterniondc logical = orientation(entity, partialTicks);
        if(logical == null) return null;
        var access = (Access) entity;
        Frame frame = access.gravityFrame();
        if(frame == null) return logical;
        SubLevel body = SableLevelApi.subLevel(entity.level(), frame.subLevelId());
        if(body == null || body.isRemoved()) return logical;
        Pose3dc pose = poses.apply(body);
        if(pose == null) return logical;
        Quaterniond target = frameOrientation(pose.orientation(), frame.localUp());
        var transition = access.gravityTransition();
        if(transition == null) return target;
        Quaterniond eased = transition.sampleTick(target, entity.tickCount, partialTicks);
        return eased == null ? null : frameOrientation(eased, UP);
    }

    // Measure eyes from the stationary feet along gravity up, including upside-down poses
    public static Vec3 eyePosition(Vec3 feet, Quaterniondc tilt, double eyeHeight){
        return feet.add(rotate(tilt, new Vec3(0, eyeHeight, 0), false));
    }

    // Preserve Sable's moving-body interpolation while using feet as the position anchor
    public static Vec3 interpolatedFeetPosition(Entity entity, float partialTicks, Function<SubLevel, Pose3dc> poses){
        Vec3 start = new Vec3(entity.xo, entity.yo, entity.zo);
        Vec3 end = entity.position();
        SubLevel tracking = SableLevelApi.tracking(entity);
        if(tracking == null || tracking.isRemoved()) return start.lerp(end, partialTicks);
        Pose3dc pose = poses.apply(tracking);
        if(pose == null) return start.lerp(end, partialTicks);
        Vec3 local = tracking.lastPose().transformPositionInverse(start)
                .lerp(tracking.logicalPose().transformPositionInverse(end), partialTicks);
        return pose.transformPosition(local);
    }

    // Cancel an existing eye-pivot translation inside a rotated render matrix
    public static Vec3 renderPivotCorrection(Quaterniondc tilt, Vec3 eyeOffset){
        return eyeOffset.subtract(rotate(tilt, eyeOffset, true));
    }

    // Account for eye interpolation using a different body pose than the model's rendered pose
    public static Vec3 renderPivotCorrection(Quaterniondc tilt, Vec3 eyeOffset, Vec3 interpolatedEyeDifference){
        return renderPivotCorrection(tilt, eyeOffset).add(rotate(tilt, interpolatedEyeDifference, true));
    }

    // Keep the physical box anchored at the player's existing feet when gravity changes
    public static Vec3 collisionCenter(Vec3 feet, Vec3 up, double height){
        return feet.add(up.scale(height / 2));
    }

    public static Vec3 feetFromCollisionCenter(Vec3 center, Vec3 up, double height){
        return center.subtract(up.scale(height / 2));
    }

    public static Vec3 feetPosition(Entity entity){ return entity.position(); }

    // Rotate player-authored controls by gravity tilt, using the same axes as the view
    public static Vec3 movementInput(Vec3 input, float speed, float yaw, Vec3 up){
        double length = input.lengthSqr();
        if(length < 1.0E-7D) return Vec3.ZERO;
        Vec3 scaled = (length > 1 ? input.normalize() : input).scale(speed);
        double angle = Math.toRadians(yaw);
        Vec3 movement = new Vec3(scaled.x * Math.cos(angle) - scaled.z * Math.sin(angle), scaled.y,
                scaled.z * Math.cos(angle) + scaled.x * Math.sin(angle));
        Quaterniond tilt = frameOrientation(new Quaterniond(), up);
        return rotate(tilt, movement, false);
    }

    public static boolean isActive(Entity entity){ return orientation(entity, 1) != null; }

    public static Vec3 toLocal(Entity entity, Vec3 vector){
        Quaterniondc frame = orientation(entity, 1);
        return frame == null ? vector : rotate(frame, vector, true);
    }

    public static Vec3 toWorld(Entity entity, Vec3 vector){
        Quaterniondc frame = orientation(entity, 1);
        return frame == null ? vector : rotate(frame, vector, false);
    }

    public static Vec3 down(Entity entity){ return toWorld(entity, new Vec3(0, -1, 0)); }

    private static @Nullable Frame resolve(Entity entity){
        if(!entity.isAlive() || entity.isSpectator() || entity.isPassenger() || entity instanceof LivingEntity living && living.isSleeping()) return null;
        Frame emitted = SubLevelGravityEmitters.resolve(entity);
        if(emitted != null) return emitted;
        if(!(entity instanceof Player player)) return null;
        Provider provider = null;
        for(Provider candidate : providers) if(candidate.enabled.test(player)){ provider = candidate; break; }
        if(provider == null) return null;
        Vec3 feet = feetPosition(player);
        LinkedHashSet<SubLevel> candidates = new LinkedHashSet<>();
        SubLevel tracking = SableLevelApi.tracking(player);
        if(tracking != null && player.onGround()) candidates.add(tracking);
        Frame prev = ((Access) player).gravityFrame();
        if(prev != null){
            SubLevel body = SableLevelApi.subLevel(player.level(), prev.subLevelId());
            if(body != null) candidates.add(body);
        }
        candidates.addAll(SableTransformApi.intersecting(player.level(), new AABB(feet, player.getEyePosition()).inflate(3.5)));
        for(SubLevel body : candidates){
            if(body.isRemoved() || body.getPlot() == null || !provider.accepts.test(player, body)) continue;
            Vec3 configured = provider.localUp.apply(body);
            Vec3 localUp = valid(configured) ? configured.normalize() : UP;
            if(body == tracking && player.onGround() || SableSubLevelHullApi.contains(body, player.getEyePosition())
                    || SableSubLevelHullApi.contains(body, feet.lerp(player.getEyePosition(), 0.5))
                    || supported(player, body, feet, localUp, 3)) return new Frame(body.getUniqueId(), localUp);
        }
        return null;
    }

    // Keep jumps above an open deck in the same frame, using actual block shapes as support
    public static boolean hasSupport(Player player, Vec3 feet, double distance){
        if(!(player instanceof Access access) || !Double.isFinite(distance) || distance <= 0) return false;
        Frame frame = access.gravityFrame();
        if(frame == null) return false;
        SubLevel body = SableLevelApi.subLevel(player.level(), frame.subLevelId());
        return body != null && !body.isRemoved() && supported(player, body, feet, frame.localUp(), distance);
    }

    static boolean supported(Entity player, SubLevel body, Vec3 feet, Vec3 up, double distance){
        Vec3 local = body.logicalPose().transformPositionInverse(feet);
        Vec3 start = local.add(up.scale(0.15)), end = local.subtract(up.scale(Math.min(distance, 4)));
        var level = body.getLevel();
        if(!level.hasChunkAt(net.minecraft.core.BlockPos.containing(start))
                || !level.hasChunkAt(net.minecraft.core.BlockPos.containing(end))) return false;
        var hit = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.BLOCK && SableLevelApi.containing(level, hit.getBlockPos()) == body;
    }

    private static Vec3 rotate(Quaterniondc frame, Vec3 vector, boolean inverse){
        Vector3d res = new Vector3d(vector.x, vector.y, vector.z);
        if(inverse) frame.transformInverse(res); else frame.transform(res);
        return new Vec3(res.x, res.y, res.z);
    }

    private static boolean valid(@Nullable Vec3 vector){
        return vector != null && Double.isFinite(vector.x) && Double.isFinite(vector.y)
                && Double.isFinite(vector.z) && Double.isFinite(vector.lengthSqr()) && vector.lengthSqr() > 1.0E-12D;
    }

    private record Provider(Predicate<Player> enabled, Function<SubLevel, @Nullable Vec3> localUp,
                            BiPredicate<Player, SubLevel> accepts){}
}
