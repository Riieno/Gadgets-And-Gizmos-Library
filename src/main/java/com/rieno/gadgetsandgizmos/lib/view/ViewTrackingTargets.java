package com.rieno.gadgetsandgizmos.lib.view;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.rieno.gadgetsandgizmos.lib.GadgetsNGizmosLibrary;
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
public final class ViewTrackingTargets{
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

    public interface Provider{
        default boolean isTrackable(Object body){ return false; }
        default List<ViewTargetLock.Target<Reference>> coneHits(Level level, ViewAcquisitionCone cone, ViewRaycast.Filter filter, ViewReference excluded){ return VanillaViewTrackingTargets.coneHits(level, cone, filter, excluded); }
        default List<ViewTargetLock.Target<Reference>> hits(Level level, List<ViewRaycast.Result> hits, ViewRaycast.Filter filter, UUID excluded){ return VanillaViewTrackingTargets.hits(level, hits, filter, excluded); }
        default ViewTargetLock.Target<Reference> resolve(Level level, Reference ref, ViewRaycast.Filter filter, UUID excluded){ return VanillaViewTrackingTargets.resolve(level, ref, filter, excluded); }
    }
    private static final Provider VANILLA = new Provider(){};
    private static volatile Provider provider = VANILLA;
    public static synchronized void register(Provider val){
        java.util.Objects.requireNonNull(val, "provider");
        if(provider != VANILLA && provider != val) throw new IllegalStateException("A view tracking provider is already registered");
        provider = val;
    }


    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                            FUNCTIONS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Prevent construction of the tracking facade
    private ViewTrackingTargets(){}

    // Keep populated bodies eligible while ignoring empty plots and tagged support blocks
    public static boolean isTrackable(@Nullable Object body){ return provider.isTrackable(body); }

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
        return provider.coneHits(level, cone, filter, excluded);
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
        return provider.hits(level, hits, filter, excludedBody);
    }

    // Recheck the original category filter and current geometry while retaining only an identity
    public static @Nullable ViewTargetLock.Target<Reference> resolve(Level level, Reference ref,
            ViewRaycast.Filter filter, @Nullable UUID excludedBody){
        return provider.resolve(level, ref, filter, excludedBody);
    }

    // The playerId accessor retains compatibility and identifies any entity UUID
    public record Reference(@Nullable UUID playerId, @Nullable UUID bodyId, @Nullable BlockPos blockPos){
        public Reference{ if(blockPos != null) blockPos = blockPos.immutable(); }
    }
}
