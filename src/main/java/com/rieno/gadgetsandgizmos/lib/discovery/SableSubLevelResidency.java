package com.rieno.gadgetsandgizmos.lib.discovery;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.mojang.serialization.Codec;
import com.rieno.gadgetsandgizmos.lib.GadgetsNGizmosLibrary;
import com.rieno.gadgetsandgizmos.lib.physics.SableLevelApi;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.ticket.SubLevelLoadingTicketType;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// Keep the chunks needed by an active Sable controller session resident
public final class SableSubLevelResidency {
    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           Constants
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    private static final ResourceLocation TICKET_ID = ResourceLocation.fromNamespaceAndPath(
            GadgetsNGizmosLibrary.MOD_ID, "sublevel_residency");
    private static final ResourceLocation LEGACY_TICKET_ID = ResourceLocation.fromNamespaceAndPath(
            "createthrusters", "sublevel_residency");
    private static final SubLevelLoadingTicketType<String> RESIDENCY_TICKET =
            SubLevelLoadingTicketType.create(TICKET_ID, Codec.STRING);
    private static final SubLevelLoadingTicketType<String> LEGACY_RESIDENCY_TICKET =
            SubLevelLoadingTicketType.create(LEGACY_TICKET_ID, Codec.STRING);

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        PRELOAD / SETUP
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Initialize the sable sub level residency
    private SableSubLevelResidency() {
    }

    // Load the Sable residency ticket type
    public static void bootstrap() {
        // Load the ticket type before Sable restores saved leases
        RESIDENCY_TICKET.name();
        LEGACY_RESIDENCY_TICKET.name();
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           Functions
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Run the ticket
    private static boolean invokeTicket(ServerSubLevel subLevel, SubLevelLoadingTicketType<String> ticket,
                                        String owner, boolean retain) {
        try {
            ServerSubLevelContainer container = SubLevelContainer.getContainer(subLevel.getLevel());
            if (container == null) {
                return false;
            }
            if(retain){
                // A restored ticket already belongs to this owner even when Sable reports no change
                container.addForceLoadTicket(subLevel, ticket, owner);
                return true;
            }
            return container.removeForceLoadTicket(subLevel, ticket, owner);
        } catch (RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    // Get the lease
    public static Lease lease(String owner) {
        if (owner == null || owner.isBlank()) {
            throw new IllegalArgumentException("A Sable residency lease requires an owner");
        }
        return new Lease(owner);
    }

    // Release this owner's restored tickets even before a new lease has adopted them
    public static void release(String owner, Collection<? extends SubLevel> subLevels){
        if(owner == null || owner.isBlank() || subLevels == null) return;
        for(SubLevel subLevel : subLevels){
            if(!(subLevel instanceof ServerSubLevel serverSubLevel)) continue;
            invokeTicket(serverSubLevel, RESIDENCY_TICKET, owner, false);
            invokeTicket(serverSubLevel, LEGACY_RESIDENCY_TICKET, owner, false);
        }
    }

    // Check restored plot chunks without waiting for unused reserved chunk slots
    public static boolean isFullyLoaded(SubLevel subLevel) {
        if (!(subLevel instanceof ServerSubLevel serverSubLevel) || serverSubLevel.isRemoved()) {
            return false;
        }
        try {
            LevelPlot plot = serverSubLevel.getPlot();
            if (plot == null) {
                return false;
            }
            var chunks = plot.getLoadedChunks();
            if(chunks == null || chunks.isEmpty()) return false;
            for(PlotChunkHolder holder : chunks){
                if(holder == null || holder.getChunk() == null) return false;
            }
            return true;
        } catch (RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    // Check whether every retained sublevel is fully available.
    public static boolean areFullyLoaded(Collection<? extends SubLevel> subLevels) {
        if (subLevels == null || subLevels.isEmpty()) {
            return false;
        }
        for (SubLevel subLevel : subLevels) {
            if (!isFullyLoaded(subLevel)) {
                return false;
            }
        }
        return true;
    }

    // Manage a Sable sublevel residency lease
    public static final class Lease implements AutoCloseable {
        // Owner
        private final String owner;
        // Tracked retained
        private final Map<UUID, ServerSubLevel> retained = new LinkedHashMap<>();
        private final TerrainLookahead lookahead = new TerrainLookahead();
        // Tracks whether lease is closed
        private boolean closed;

        // Initialize the lease
        private Lease(String owner) {
            this.owner = owner;
        }

        // Get the owner
        public String owner() {
            return owner;
        }

        // Get the retained sublevel ids
        public Set<UUID> retainedSubLevelIds() {
            return Set.copyOf(retained.keySet());
        }

        // Retain the lease
        public void retain(SubLevel subLevel) {
            if (closed || !(subLevel instanceof ServerSubLevel serverSubLevel)
                    || serverSubLevel.isRemoved()) {
                return;
            }
            ServerSubLevel prev = retained.get(serverSubLevel.getUniqueId());
            if (prev == serverSubLevel) {
                return;
            }
            if (prev != null) {
                release(prev);
            }
            // Remove the old Create Thrusters ticket before retaining the renamed library ticket
            invokeTicket(serverSubLevel, LEGACY_RESIDENCY_TICKET, owner, false);
            if (invokeTicket(serverSubLevel, RESIDENCY_TICKET, owner, true)) {
                retained.put(serverSubLevel.getUniqueId(), serverSubLevel);
            }
        }

        // Sync the lease
        public void synchronize(Collection<? extends SubLevel> subLevels) {
            if (closed) {
                return;
            }
            Map<UUID, SubLevel> desired = new LinkedHashMap<>();
            if (subLevels != null) {
                for (SubLevel subLevel : subLevels) {
                    if (subLevel instanceof ServerSubLevel && !subLevel.isRemoved()) {
                        desired.put(subLevel.getUniqueId(), subLevel);
                    }
                }
            }
            for (UUID retainedId : new LinkedHashSet<>(retained.keySet())) {
                if (!desired.containsKey(retainedId)) {
                    release(retained.remove(retainedId));
                }
            }
            desired.values().forEach(this::retain);
        }

        // Prepare horizontal terrain while keeping ship residency on Sable's ticket API
        public void prefetchMovingChunks(){
            lookahead.synchronize(retained.values());
        }

        // Detach the lease
        public void detach(){
            lookahead.close();
            retained.clear();
            closed = true;
        }

        // Close the lease
        @Override
        public void close(){
            if(closed) return;
            for(ServerSubLevel subLevel : new LinkedHashSet<>(retained.values())) release(subLevel);
            detach();
        }

        // Release the lease
        private void release(ServerSubLevel subLevel){
            if(subLevel == null) return;
            invokeTicket(subLevel, RESIDENCY_TICKET, owner, false);
            invokeTicket(subLevel, LEGACY_RESIDENCY_TICKET, owner, false);
        }
    }

    public static final class TerrainLookahead implements AutoCloseable{
        private final Map<ServerLevel, MovingChunkResidency.Lease> terrain = new LinkedHashMap<>();
        private final Map<ServerLevel, Long> terrainTicks = new LinkedHashMap<>();
        private boolean closed;

        public void synchronize(Collection<? extends SubLevel> subLevels){
            if(closed) return;
            Map<ServerLevel, Map<UUID, MovingChunkResidency.Region>> regions = new LinkedHashMap<>();
            for(SubLevel subLevel : subLevels){
                if(!(subLevel instanceof ServerSubLevel body) || body.isRemoved()) continue;
                ServerLevel level = body.getLevel();
                if(level == null || Long.valueOf(level.getGameTime()).equals(terrainTicks.get(level))) continue;
                var levelRegions = regions.computeIfAbsent(level, key -> new LinkedHashMap<>());
                try{
                    RigidBodyHandle handle = RigidBodyHandle.of(body);
                    if(handle == null || !handle.isValid()) continue;
                    Vector3d velocity = handle.getLinearVelocity(new Vector3d());
                    if(Math.abs(velocity.x) <= 0.05D && Math.abs(velocity.z) <= 0.05D) continue;
                    var bounds = body.boundingBox();
                    if(bounds == null) continue;
                    levelRegions.put(body.getUniqueId(), new MovingChunkResidency.Region(
                            new AABB(bounds.minX(), bounds.minY(), bounds.minZ(), bounds.maxX(), bounds.maxY(), bounds.maxZ()),
                            new Vec3(velocity.x, velocity.y, velocity.z)));
                }catch(RuntimeException | LinkageError ignored){
                    // Sable retains its normal terrain loading while a physics handle is unavailable
                }
            }
            for(var entry : regions.entrySet()){
                ServerLevel level = entry.getKey();
                var bodies = entry.getValue();
                List<MovingChunkResidency.TrackedRegion> tracks = new ArrayList<>();
                if(!bodies.isEmpty()){
                    for(var player : level.players()){
                        SubLevel riding = SableLevelApi.tracking(player);
                        if(riding == null) continue;
                        var hull = bodies.get(riding.getUniqueId());
                        if(hull == null) continue;
                        var passenger = new MovingChunkResidency.Region(player.getBoundingBox(), hull.velocity());
                        tracks.add(new MovingChunkResidency.TrackedRegion(player.getUUID(), passenger, true));
                    }
                }
                bodies.forEach((id, hull) -> tracks.add(new MovingChunkResidency.TrackedRegion(id, hull, false)));
                terrain.computeIfAbsent(level, MovingChunkResidency::lease).synchronizeTracked(tracks);
                terrainTicks.put(level, level.getGameTime());
            }
            for(ServerLevel level : new LinkedHashSet<>(terrain.keySet())){
                if(regions.containsKey(level) || Long.valueOf(level.getGameTime()).equals(terrainTicks.get(level))) continue;
                terrain.remove(level).close();
                terrainTicks.remove(level);
            }
        }

        // Terrain prediction is temporary even when ship tickets survive a server restart
        @Override
        public void close(){
            if(closed) return;
            closed = true;
            terrain.values().forEach(MovingChunkResidency.Lease::close);
            terrain.clear();
            terrainTicks.clear();
        }
    }
}
