package com.rieno.gadgetsandgizmos.lib.view;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.rieno.gadgetsandgizmos.lib.GadgetsNGizmosLibrary;
import com.rieno.gadgetsandgizmos.lib.view.ViewTrackingTargets.Reference;
import com.rieno.gadgetsandgizmos.lib.probe.LoadedTerrainAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.Comparator;

// Resolve entity and SubLevel ray hits into live world bounds without loading missing targets
public final class VanillaViewTrackingTargets{
    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                            CONSTANTS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Exclude bodies made entirely from blocks supplied by the owning mods
    public static final TagKey<Block> IGNORED_BLOCKS = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath(GadgetsNGizmosLibrary.MOD_ID, "view_tracking_ignored"));
    public static final double ACQUISITION_RADIUS = 1.5;
    public static final double ACQUISITION_HALF_ANGLE = 15;
    private static final int MAX_CONE_CANDIDATES = 32;

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                            FUNCTIONS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Prevent construction of the tracking facade
    private VanillaViewTrackingTargets(){}

    // Keep populated bodies eligible while ignoring empty plots and tagged support blocks


    // Supplement precise ray hits with nearby visible targets in a widening acquisition volume
    public static List<ViewTargetLock.Target<Reference>> acquire(Level level, ViewPose pose, double length,
            ViewRaycast.Filter filter, @Nullable ViewReference excluded, List<ViewRaycast.Result> samples){
        UUID excludedBody = excluded == null ? null : excluded.subLevelId();
        List<ViewTargetLock.Target<Reference>> targets = new ArrayList<>(hits(level, samples, filter, excludedBody));
        double range = Double.isFinite(length) ? Math.clamp(length, 0, ViewRaycast.MAX_LENGTH) : 0;
        targets.addAll(coneHits(level, new ViewAcquisitionCone(pose.position(), pose.forward(), range,
                ACQUISITION_RADIUS, ACQUISITION_HALF_ANGLE), filter, excluded));
        return List.copyOf(targets);
    }

    // Test loaded entity and body bounds before confirming an actual filtered geometric hit
    public static List<ViewTargetLock.Target<Reference>> coneHits(Level level, ViewAcquisitionCone cone,
            ViewRaycast.Filter filter, @Nullable ViewReference excluded){
        if(level == null || level.isClientSide || cone.range() <= 0) return List.of();
        var root = com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces.root(level);
        if(root == null) return List.of();
        UUID excludedBody = excluded == null ? null : excluded.subLevelId();
        List<Candidate> candidates = new ArrayList<>();
        for(var player : root.players()){
            var target = resolve(root, new Reference(player.getUUID(), null, null), filter, excludedBody);
            if(target != null) addCandidate(candidates, cone, target);
        }
        for(Entity entity : root.getEntities((Entity)null, cone.bounds(),
                candidate -> !(candidate instanceof net.minecraft.world.entity.player.Player)
                        && candidate.isAlive() && candidate.isPickable() && !candidate.isSpectator())){
            var target = resolve(root, new Reference(entity.getUUID(), null, null), filter, excludedBody);
            if(target != null) addCandidate(candidates, cone, target);
        }

        candidates.sort(Comparator.comparingDouble(candidate ->
                ViewTargetLock.distanceSquared(cone.origin(), candidate.target().bounds())));
        for(Candidate candidate : candidates.subList(0, Math.min(MAX_CONE_CANDIDATES, candidates.size()))){
            for(Vec3 point : probePoints(candidate)){
                if(!cone.contains(point) || point.distanceToSqr(cone.origin()) < 1.0E-12) continue;
                double length = Math.min(cone.range(), cone.origin().distanceTo(point) + .05);
                ViewRaycast.Result hit = ViewRaycast.traceToward(root, cone.origin(), point, length, filter, excluded);
                Reference ref = candidate.target().key();
                boolean matches = ref.playerId() != null ? "entity".equals(hit.kind())
                        && ref.playerId().toString().equals(hit.entityId())
                        : "block".equals(hit.kind()) && ref.bodyId().equals(hit.subLevelId());
                if(!matches || !cone.contains(hit.position())) continue;
                var targets = hits(root, List.of(hit), filter, excludedBody);
                if(!targets.isEmpty()) return targets;
            }
        }
        return List.of();
    }

    private static void addCandidate(List<Candidate> candidates, ViewAcquisitionCone cone,
                                     ViewTargetLock.Target<Reference> target){
        Vec3 point = cone.point(target.bounds());
        if(point != null) candidates.add(new Candidate(target, point));
    }

    // Probe both the volume intersection and other visible parts of hollow or partly covered targets
    private static List<Vec3> probePoints(Candidate candidate){
        List<Vec3> points = new ArrayList<>();
        points.add(candidate.point());
        AABB bounds = candidate.target().bounds();
        Vec3 center = bounds.getCenter();
        points.add(center);
        if(candidate.target().key().playerId() != null){
            points.add(new Vec3(center.x, bounds.maxY - bounds.getYsize() * .15, center.z));
            return points;
        }
        for(int idx = 0; idx < 8; idx++){
            Vec3 corner = new Vec3((idx & 1) == 0 ? bounds.minX : bounds.maxX,
                    (idx & 2) == 0 ? bounds.minY : bounds.maxY, (idx & 4) == 0 ? bounds.minZ : bounds.maxZ);
            points.add(center.lerp(corner, .85));
        }
        return points;
    }

    private record Candidate(ViewTargetLock.Target<Reference> target, Vec3 point){}

    // Convert only supported ray hits, leaving selection and lock lifetime to the caller
    public static List<ViewTargetLock.Target<Reference>> hits(Level level, List<ViewRaycast.Result> hits,
            ViewRaycast.Filter filter, @Nullable UUID excludedBody){
        List<ViewTargetLock.Target<Reference>> targets = new ArrayList<>();
        for(ViewRaycast.Result hit : hits){
            Reference ref = null;
            if("entity".equals(hit.kind())){
                try{ ref = new Reference(UUID.fromString(hit.entityId()), null, null); }
                catch(IllegalArgumentException err){ continue; }
            }else if("block".equals(hit.kind()) && hit.subLevelId() != null){
                ref = new Reference(null, hit.subLevelId(), hit.localBlockPos());
            }
            if(ref == null) continue;
            var target = resolve(level, ref, filter, excludedBody);
            if(target != null) targets.add(target);
        }
        return List.copyOf(targets);
    }

    // Recheck the original category filter and current geometry while retaining only an identity
    public static @Nullable ViewTargetLock.Target<Reference> resolve(Level level, Reference ref,
            ViewRaycast.Filter filter, @Nullable UUID excludedBody){
        var root = com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces.root(level);
        if(root == null || ref == null || ref.playerId() == null) return null;
        Entity entity = root.getEntity(ref.playerId());
        if(entity == null) entity = root.getPlayerByUUID(ref.playerId());
        if(entity == null || !entity.isAlive() || entity.isSpectator() || !entity.isPickable() || !filter.accepts(entity, null)) return null;
        return new ViewTargetLock.Target<>(ref, entity.getBoundingBox());
    }

    // The playerId accessor retains compatibility and identifies any entity UUID

}
