package com.rieno.gadgetsandgizmos.lib.physics;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.entity.EntitySubLevelUtil;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.LevelPoseProviderExtension;
import net.minecraft.world.entity.Entity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

// Transform positions and directions through live Sable SubLevels
public final class SableTransformApi {
    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        PRELOAD / SETUP
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Initialize the Sable transform API
    private SableTransformApi() {
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           Functions
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Transform a local point between body frames through their world poses.
    public static Vec3 transformPositionBetween(Pose3dc targetPose, Pose3dc sourcePose, Vec3 pos){
        Vector3d world = new Vector3d(pos.x, pos.y, pos.z);
        sourcePose.transformPosition(world);
        targetPose.transformPositionInverse(world);
        return new Vec3(world.x, world.y, world.z);
    }

    // Follow the active picking or rendering poses without loading client classes on the server
    public static Vec3 contextualPosition(@Nullable Level level, @Nullable SubLevel source, Vec3 pos,
                                          @Nullable SubLevel target){
        if(source == target) return pos;
        Vector3d res = new Vector3d(pos.x, pos.y, pos.z);
        if(source != null){
            Pose3dc pose = level instanceof LevelPoseProviderExtension ctx ? ctx.sable$getPose(source) : source.logicalPose();
            pose.transformPosition(res);
        }
        if(target != null){
            Pose3dc pose = level instanceof LevelPoseProviderExtension ctx ? ctx.sable$getPose(target) : target.logicalPose();
            pose.transformPositionInverse(res);
        }
        return new Vec3(res.x, res.y, res.z);
    }

    // Rotate a local vector between body frames without translating, normalizing or reversing it.
    public static Vec3 transformDirectionBetween(Pose3dc targetPose, Pose3dc sourcePose, Vec3 dir){
        Vector3d world = new Vector3d(dir.x, dir.y, dir.z);
        sourcePose.orientation().transform(world);
        targetPose.orientation().transformInverse(world);
        return new Vec3(world.x, world.y, world.z);
    }

    // Convert one world direction to SubLevel space
    public static Vec3 toLocalDirection(@Nullable SubLevel subLevel, Vec3 dir) {
        if (dir == null || dir.lengthSqr() < 1.0E-6D) {
            return dir;
        }
        return subLevel == null ? dir.normalize() : subLevel.logicalPose().transformNormalInverse(dir).normalize();
    }

    // Convert one local direction to world space
    public static Vec3 toWorldDirection(@Nullable SubLevel subLevel, Vec3 dir) {
        if (dir == null || dir.lengthSqr() < 1.0E-6D) {
            return dir;
        }
        return subLevel == null ? dir.normalize() : subLevel.logicalPose().transformNormal(dir).normalize();
    }

    // Rotate a world vector to body space while preserving distances, speeds and null values
    public static @Nullable Vec3 toLocalVector(@Nullable SubLevel subLevel, @Nullable Vec3 val){
        if(subLevel == null || val == null) return val;
        Vector3d res = new Vector3d(val.x, val.y, val.z);
        subLevel.logicalPose().orientation().transformInverse(res);
        return new Vec3(res.x, res.y, res.z);
    }

    // Rotate a body vector to world space without normalizing or applying body scale
    public static @Nullable Vec3 toWorldVector(@Nullable SubLevel subLevel, @Nullable Vec3 val){
        if(subLevel == null || val == null) return val;
        Vector3d res = new Vector3d(val.x, val.y, val.z);
        subLevel.logicalPose().orientation().transform(res);
        return new Vec3(res.x, res.y, res.z);
    }

    // Convert one block direction to SubLevel space
    public static Vec3 toLocalDirection(BlockEntity blockEntity, Vec3 dir) {
        return toLocalDirection(SableLevelApi.containing(blockEntity), dir);
    }

    // Convert one block direction to world space
    public static Vec3 toWorldDirection(BlockEntity blockEntity, Vec3 dir) {
        return toWorldDirection(SableLevelApi.containing(blockEntity), dir);
    }

    // Convert one world position to SubLevel space
    public static @Nullable Vec3 toLocalPosition(@Nullable SubLevel subLevel, @Nullable Vec3 pos) {
        return subLevel == null || pos == null ? pos : subLevel.logicalPose().transformPositionInverse(pos);
    }

    // Convert one local position to world space
    public static @Nullable Vec3 toWorldPosition(@Nullable SubLevel subLevel, @Nullable Vec3 pos) {
        return subLevel == null || pos == null ? pos : subLevel.logicalPose().transformPosition(pos);
    }

    // Convert one block position to SubLevel space
    public static @Nullable Vec3 toLocalPosition(BlockEntity blockEntity, @Nullable Vec3 pos) {
        return toLocalPosition(SableLevelApi.containing(blockEntity), pos);
    }

    // Convert one block position to world space
    public static @Nullable Vec3 toWorldPosition(BlockEntity blockEntity, @Nullable Vec3 pos) {
        return toWorldPosition(SableLevelApi.containing(blockEntity), pos);
    }

    // Project one position out through nested SubLevels
    public static @Nullable Vec3 projectOut(Level level, @Nullable Vec3 pos) {
        if(!com.rieno.gadgetsandgizmos.lib.compat.MixinCompatibility.isModLoaded("sable")) return pos;
        if (level == null || pos == null) {
            return pos;
        }
        Vec3 projected = pos;
        for (int idx = 0; idx < 8; idx++) {
            Vec3 next = Sable.HELPER.projectOutOfSubLevel(level, projected);
            if (next == null || next.distanceToSqr(projected) <= 1.0E-12D) {
                return projected;
            }
            projected = next;
        }
        return projected;
    }

    // Project one position out through its immediate SubLevel
    public static @Nullable Vec3 projectOutOne(Level level, @Nullable Vec3 pos) {
        if(!com.rieno.gadgetsandgizmos.lib.compat.MixinCompatibility.isModLoaded("sable")) return pos;
        return level == null || pos == null ? pos : Sable.HELPER.projectOutOfSubLevel(level, pos);
    }

    // Position a centered block model in a reference body's preview frame
    public static Vec3 relativeBlockOrigin(Pose3dc source, Pose3dc reference, BlockPos referenceOrigin, BlockPos pos){
        Vector3d point = new Vector3d(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D);
        source.transformPosition(point);
        reference.transformPositionInverse(point);
        return new Vec3(point.x - referenceOrigin.getX() - 0.5D,
                point.y - referenceOrigin.getY() - 0.5D, point.z - referenceOrigin.getZ() - 0.5D);
    }

    // Measure distance through SubLevel transforms
    public static double distanceSquared(Level level, Vec3 from, Vec3 to) {
        if (from == null || to == null) {
            return Double.MAX_VALUE;
        }
        if(!com.rieno.gadgetsandgizmos.lib.compat.MixinCompatibility.isModLoaded("sable")) return from.distanceToSqr(to);
        return Sable.HELPER.distanceSquaredWithSubLevels(level, from, to.x, to.y, to.z);
    }

    // Get loaded SubLevels intersecting one world box
    public static List<SubLevel> intersecting(Level level, AABB bounds) {
        if (level == null || bounds == null) {
            return List.of();
        }
        List<SubLevel> subLevels = new ArrayList<>();
        for (SubLevel subLevel : Sable.HELPER.getAllIntersecting(level, new BoundingBox3d(bounds))) {
            if (subLevel != null && !subLevel.isRemoved()) {
                subLevels.add(subLevel);
            }
        }
        return List.copyOf(subLevels);
    }

    // Move one entity into a SubLevel
    public static void kick(SubLevel subLevel, Entity entity) {
        if (subLevel != null && entity != null) {
            EntitySubLevelUtil.kickEntity(subLevel, entity);
        }
    }
}
