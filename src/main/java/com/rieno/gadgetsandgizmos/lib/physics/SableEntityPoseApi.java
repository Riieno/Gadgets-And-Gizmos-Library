package com.rieno.gadgetsandgizmos.lib.physics;

import dev.ryanhcode.sable.api.math.LevelReusedVectors;
import dev.ryanhcode.sable.api.math.OrientedBoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

import java.util.LinkedHashSet;

// Test a proposed entity size around its feet in the same frame used for physical collision
public final class SableEntityPoseApi{
    private static final double MARGIN = 1.0E-5D;
    private static final ThreadLocal<LevelReusedVectors> VECTORS = ThreadLocal.withInitial(LevelReusedVectors::new);

    private SableEntityPoseApi(){}

    // Check root blocks, collidable entities and loaded sublevel shapes without changing the current pose
    public static boolean canFit(Entity entity, EntityDimensions dimensions, Quaterniondc orientation){
        Level level = entity.level();
        var sink = VECTORS.get();
        Vector3d up = orientation.transform(new Vector3d(0, 1, 0));
        Vec3 center = SubLevelGravityApi.collisionCenter(entity.position(), new Vec3(up.x, up.y, up.z), dimensions.height());
        var box = new OrientedBoundingBox3d(center.x, center.y, center.z,
                Math.max(MARGIN, dimensions.width() - MARGIN * 2), Math.max(MARGIN, dimensions.height() - MARGIN * 2),
                Math.max(MARGIN, dimensions.width() - MARGIN * 2), orientation, sink);
        Vector3d[] corners = new Vector3d[8];
        for(int idx = 0; idx < corners.length; idx++) corners[idx] = new Vector3d();
        box.vertices(corners);
        double minX = Double.POSITIVE_INFINITY, minY = minX, minZ = minX;
        double maxX = Double.NEGATIVE_INFINITY, maxY = maxX, maxZ = maxX;
        for(Vector3d point : corners){
            minX = Math.min(minX, point.x); minY = Math.min(minY, point.y); minZ = Math.min(minZ, point.z);
            maxX = Math.max(maxX, point.x); maxY = Math.max(maxY, point.y); maxZ = Math.max(maxZ, point.z);
        }
        AABB bounds = new AABB(minX, minY, minZ, maxX, maxY, maxZ);
        var obstacle = new OrientedBoundingBox3d(sink);
        var penetration = new Vector3d();
        for(var shape : level.getBlockCollisions(entity, bounds)){
            for(AABB part : shape.toAabbs()) if(overlaps(box, obstacle, part, null, penetration)) return false;
        }
        for(var shape : level.getEntityCollisions(entity, bounds)){
            for(AABB part : shape.toAabbs()) if(overlaps(box, obstacle, part, null, penetration)) return false;
        }
        var border = level.getWorldBorder();
        if(border.isInsideCloseToBorder(entity, bounds)){
            for(AABB part : border.getCollisionShape().toAabbs()){
                if(overlaps(box, obstacle, part, null, penetration)) return false;
            }
        }
        var bodies = new LinkedHashSet<>(SableTransformApi.intersecting(level, bounds.inflate(MARGIN)));
        SubLevel tracking = SableLevelApi.tracking(entity);
        if(tracking != null) bodies.add(tracking);
        for(SubLevel body : bodies){
            if(body.isRemoved() || body.getPlot() == null) continue;
            Pose3dc pose = body.logicalPose();
            var local = new BoundingBox3d(bounds).transformInverse(pose);
            Level plotLevel = body.getLevel();
            CollisionContext context = CollisionContext.of(entity);
            for(BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(local.minX, local.minY - 1, local.minZ),
                    BlockPos.containing(local.maxX, local.maxY, local.maxZ))){
                if(!plotLevel.hasChunkAt(pos)) continue;
                var state = plotLevel.getBlockState(pos);
                if(state.isAir()) continue;
                for(AABB part : state.getCollisionShape(plotLevel, pos, context).toAabbs()){
                    if(overlaps(box, obstacle, part.move(pos), pose, penetration)) return false;
                }
            }
        }
        return true;
    }

    private static boolean overlaps(OrientedBoundingBox3d box, OrientedBoundingBox3d obstacle,
            AABB bounds, Pose3dc pose, Vector3d penetration){
        Vec3 center = bounds.getCenter();
        obstacle.getPosition().set(center.x, center.y, center.z);
        obstacle.getDimensions().set(bounds.getXsize(), bounds.getYsize(), bounds.getZsize());
        if(pose == null){
            obstacle.getOrientation().identity();
        }else{
            pose.transformPosition(obstacle.getPosition());
            obstacle.getOrientation().set(pose.orientation());
            obstacle.getDimensions().mul(pose.scale());
        }
        OrientedBoundingBox3d.sat(box, obstacle, penetration);
        return Double.isFinite(penetration.lengthSquared()) && penetration.lengthSquared() > MARGIN * MARGIN;
    }
}
