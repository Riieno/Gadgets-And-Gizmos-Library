package com.rieno.gadgetsandgizmos.lib.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.rieno.gadgetsandgizmos.lib.physics.SubLevelGravityApi;
import com.rieno.gadgetsandgizmos.lib.physics.SableLevelApi;
import dev.ryanhcode.sable.api.math.LevelReusedVectors;
import dev.ryanhcode.sable.sublevel.entity_collision.SubLevelEntityCollision;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Keep the collision box and every tracking substep pivoted around the player's feet
@Mixin(value = SubLevelEntityCollision.class, remap = false)
public abstract class SubLevelGravityCollisionMixin{
    // Resolve the grounded downward component against each moving deck pose, not its end-of-tick normal
    @WrapOperation(method = "collide", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lorg/joml/Vector3d;fma(DLorg/joml/Vector3dc;)Lorg/joml/Vector3d;"))
    private static Vector3d gadgetsngizmos$deckNormalMotion(Vector3d motion, double fraction, Vector3dc velocity,
            Operation<Vector3d> original, @Local(argsOnly = true) Entity entity,
            @Local(name = "i") int step, @Local(name = "substeps") int substeps){
        var tracking = SableLevelApi.tracking(entity);
        if(entity.onGround() && tracking != null && entity instanceof SubLevelGravityApi.Access access
                && access.gravityFrame() != null && tracking.getUniqueId().equals(access.gravityFrame().subLevelId())){
            var end = SubLevelGravityApi.orientation(entity, 1);
            var current = SubLevelGravityApi.orientation(entity, (float) step / substeps);
            if(end != null && current != null){
                Vec3 aligned = SubLevelGravityApi.supportVelocity(new Vec3(velocity.x(), velocity.y(), velocity.z()), end, current);
                return original.call(motion, fraction, new Vector3d(aligned.x, aligned.y, aligned.z));
            }
        }
        return original.call(motion, fraction, velocity);
    }

    @Inject(method = "transformEntityBoundsCenter", at = @At("HEAD"), cancellable = true)
    private static void gadgetsngizmos$feetPivot(LevelReusedVectors sink, Quaterniondc orientation, Entity entity,
            Vector3d center, CallbackInfo ci){
        if(orientation == null || !SubLevelGravityApi.isActive(entity)) return;
        Vector3d axis = orientation.transform(new Vector3d(0, 1, 0));
        Vec3 position = SubLevelGravityApi.collisionCenter(entity.position(), new Vec3(axis.x, axis.y, axis.z),
                entity.getBoundingBox().getYsize());
        center.set(position.x, position.y, position.z);
        ci.cancel();
    }

    @WrapOperation(method = "collide", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lorg/joml/Vector3d;fma(DLorg/joml/Vector3dc;)Lorg/joml/Vector3d;"),
            slice = @Slice(from = @At(value = "INVOKE", target = "Ldev/ryanhcode/sable/sublevel/entity_collision/SubLevelEntityCollision;getHitBoxYaw(Ldev/ryanhcode/sable/companion/math/Pose3dc;)D"),
                    to = @At(value = "INVOKE", ordinal = 0, target = "Ldev/ryanhcode/sable/api/math/OrientedBoundingBox3d;setOrientation(Lorg/joml/Quaterniondc;)Ldev/ryanhcode/sable/api/math/OrientedBoundingBox3d;")))
    private static Vector3d gadgetsngizmos$startAtFeet(Vector3d center, double offset, Vector3dc up,
            Operation<Vector3d> original, @Local(argsOnly = true) Entity entity){
        return original.call(center, SubLevelGravityApi.isActive(entity) ? -entity.getBoundingBox().getYsize() / 2 : offset, up);
    }

    @WrapOperation(method = "collide", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lorg/joml/Vector3d;fma(DLorg/joml/Vector3dc;)Lorg/joml/Vector3d;"),
            slice = @Slice(from = @At(value = "INVOKE", target = "Ldev/ryanhcode/sable/sublevel/entity_collision/SubLevelEntityCollision;getHitBoxYaw(Ldev/ryanhcode/sable/companion/math/Pose3dc;)D"),
                    to = @At(value = "INVOKE", ordinal = 0, target = "Ldev/ryanhcode/sable/api/math/OrientedBoundingBox3d;setOrientation(Lorg/joml/Quaterniondc;)Ldev/ryanhcode/sable/api/math/OrientedBoundingBox3d;")))
    private static Vector3d gadgetsngizmos$finishAtFeet(Vector3d center, double offset, Vector3dc up,
            Operation<Vector3d> original, @Local(argsOnly = true) Entity entity){
        return original.call(center, SubLevelGravityApi.isActive(entity) ? entity.getBoundingBox().getYsize() / 2 : offset, up);
    }

}
