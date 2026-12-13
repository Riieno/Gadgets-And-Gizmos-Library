package com.rieno.gadgetsandgizmos.lib.shipping;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import com.rieno.gadgetsandgizmos.lib.navigation.DockTrafficGeometry;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

// Choose the next valid Ship Dock stop without depending on the live controller runtime
public final class ShipDockScheduler {
    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           Constants
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    private static final long REQUEST_TIMEOUT_TICKS = 100L;
    private static final double ARRIVAL_READY_DISTANCE = 16.0D;
    private static final long ARRIVAL_READY_ETA_TICKS = 40L;
    private static final Map<MinecraftServer, ShipDockScheduler> INSTANCES =
            new WeakHashMap<>();
    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                            DEFAULTS
                                                       #################
                                                           Variables
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Tracked requests
    private final Map<RequestKey, DockRequest> requests = new HashMap<>();
    private final Map<RequestKey, ClearanceReservation> clearanceReservations = new HashMap<>();
    private final Map<DockSlot, Boolean> observedOccupancy = new HashMap<>();
    private final Map<RequestKey, java.lang.ref.WeakReference<java.util.function.Consumer<Lease>>> listeners = new HashMap<>();
    private final Map<UUID, List<com.rieno.gadgetsandgizmos.lib.navigation.FleetSnapshot.QueueEntry>> publishedQueues = new HashMap<>();
    private long nextCleanupTick = Long.MAX_VALUE;
    private long lastCleanupTick = Long.MIN_VALUE;
    private Set<UUID> accessBlockers;
    // Next connector offsets
    private final Map<UUID, Integer> nextConnectorOffsets = new HashMap<>();
    // Next sequence
    private long nextSequence;
    // Tracks whether ship dock scheduler is shutting down
    private boolean shuttingDown;

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        PRELOAD / SETUP
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Initialize the ship dock scheduler
    public ShipDockScheduler() {
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           Functions
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Get the ship dock scheduler value
    public static synchronized ShipDockScheduler get(MinecraftServer server) {
        return INSTANCES.computeIfAbsent(server, ignored -> new ShipDockScheduler());
    }

    // Shut down the ship dock scheduler
    public static synchronized void shutdown(MinecraftServer server) {
        if (server == null) {
            return;
        }
        INSTANCES.computeIfAbsent(server, ignored -> new ShipDockScheduler())
                .clearForShutdown();
    }

    // Finish the shutdown
    public static synchronized void finishShutdown(MinecraftServer server) {
        if (server != null) {
            INSTANCES.remove(server);
        }
    }

    /**
     * Resolve a queue holding point and move it outside retained-route
     * corridors. This changes only parking geometry; leases and route
     * ownership remain unchanged.
     */
    public static Vec3 resolveHoldingPosition(
            Vec3 anchor,
            Vec3 outwardDirection,
            HoldingPlacement placement,
            double verticalOffset,
            Collection<List<Vec3>> retainedRoutes,
            double routeClearance
    ) {
        Vec3 origin = finite(anchor);
        Vec3 outward = horizontalUnit(
                outwardDirection, new Vec3(0.0D, 0.0D, 1.0D));
        Vec3 lateral = new Vec3(-outward.z, 0.0D, outward.x);
        HoldingPlacement safe = placement == null
                ? HoldingPlacement.NONE : placement;
        Vec3 preferredSide = lateral.scale(safe.lateral() < 0.0D ? -1.0D : 1.0D);
        Vec3 resolved = origin
                .add(outward.scale(safe.outward()))
                .add(lateral.scale(safe.lateral()))
                .add(0.0D, Double.isFinite(verticalOffset) ? verticalOffset : 0.0D, 0.0D);
        double clearance = Double.isFinite(routeClearance)
                ? Math.max(0.0D, routeClearance) : 0.0D;
        Collection<List<Vec3>> routes = retainedRoutes == null
                ? List.of() : retainedRoutes;
        for (int pass = 0; pass < 8 && clearance > 0.0D; pass++) {
            RouteClearance nearest = nearestRoute(resolved, routes);
            if (!nearest.found() || nearest.distance() + 1.0E-6D >= clearance) break;
            Vec3 normal = new Vec3(
                    -nearest.direction().z, 0.0D, nearest.direction().x);
            if (normal.lengthSqr() <= 1.0E-12D) {
                normal = horizontalUnit(
                        resolved.subtract(nearest.position()), preferredSide);
            }
            double side = normal.dot(resolved.subtract(nearest.position()));
            if (Math.abs(side) <= 1.0E-8D) side = normal.dot(preferredSide);
            resolved = resolved.add(normal.scale(Math.copySign(
                    clearance - nearest.distance() + 0.25D,
                    Math.abs(side) <= 1.0E-8D ? 1.0D : side)));
        }
        return resolved;
    }

    // Request the ship dock scheduler
    public synchronized Lease request(
            UUID requester,
            List<DockSlot> candidateDocks,
            Set<DockSlot> occupiedDocks,
            @Nullable DockSlot ownedDock,
            long gameTime
    ) {
        return request(RequestKey.primary(requester), candidateDocks, occupiedDocks,
                ownedDock, RequestPriority.DEFAULT, VesselEnvelope.DEFAULT, gameTime);
    }

    // Request the ship dock scheduler
    public synchronized Lease request(
            UUID requester,
            List<DockSlot> candidateDocks,
            Set<DockSlot> occupiedDocks,
            @Nullable DockSlot ownedDock,
            RequestPriority priority,
            long gameTime
    ) {
        return request(RequestKey.primary(requester), candidateDocks, occupiedDocks,
                ownedDock, priority, VesselEnvelope.DEFAULT, gameTime);
    }

    // Request one named ship resource channel
    public Lease request(MinecraftServer server, RequestKey requester,
            List<DockSlot> candidateDocks, Set<DockSlot> occupiedDocks,
            @Nullable DockSlot ownedDock, RequestPriority priority, VesselEnvelope vessel){
        if(server == null) return Lease.NONE;
        return request(requester, candidateDocks, occupiedDocks, ownedDock,
                priority, vessel, server.getTickCount());
    }

    // Request one named ship resource channel using a shared monotonic tick
    public synchronized Lease request(
            RequestKey requester,
            List<DockSlot> candidateDocks,
            Set<DockSlot> occupiedDocks,
            @Nullable DockSlot ownedDock,
            RequestPriority priority,
            VesselEnvelope vessel,
            long gameTime
    ) {
        return request(requester, candidateDocks, occupiedDocks, ownedDock, priority, vessel, gameTime, Map.of());
    }

    // Accept the ship's measured access to each berth before the dock allocates its connector
    public Lease requestPreferred(MinecraftServer server, RequestKey requester, List<DockSlot> candidates,
            Set<DockSlot> occupied, @Nullable DockSlot owned, RequestPriority priority, VesselEnvelope vessel,
            Map<DockSlot, AccessReport> access){
        if(server == null) return Lease.NONE;
        return request(requester, candidates, occupied, owned, priority, vessel, server.getTickCount(), access);
    }

    public synchronized Lease request(RequestKey requester, List<DockSlot> candidateDocks, Set<DockSlot> occupiedDocks,
            @Nullable DockSlot ownedDock, RequestPriority priority, VesselEnvelope vessel, long gameTime,
            Map<DockSlot, AccessReport> access){
        if (shuttingDown || requester == null || requester.ownerId() == null) {
            return Lease.NONE;
        }
        cleanup(gameTime);
        List<DockSlot> candidates = candidateDocks == null ? List.of()
                : List.copyOf(new LinkedHashSet<>(candidateDocks));
        Set<DockSlot> occupied = occupiedDocks == null ? Set.of()
                : Set.copyOf(new LinkedHashSet<>(occupiedDocks));
        RequestPriority requestPriority = priority == null ? RequestPriority.DEFAULT : priority;
        VesselEnvelope requestVessel = vessel == null ? VesselEnvelope.DEFAULT : vessel;

        DockRequest req = requests.get(requester);
        Map<DockSlot, AccessReport> reports = access == null ? Map.of() : Map.copyOf(access);
        if(req != null && req.candidates.equals(candidates) && req.occupiedDocks.equals(occupied)
                && java.util.Objects.equals(req.ownedDock, ownedDock) && req.priority.equals(requestPriority)
                && req.vessel.equals(requestVessel) && req.access.equals(reports)){
            req.lastSeen = gameTime;
            return req.publishedLease;
        }
        if (req == null) {
            req = new DockRequest(
                    requester, nextSequence++, candidates, occupied, ownedDock,
                    requestPriority, requestVessel, gameTime, gameTime);
            requests.put(requester, req);
        } else {
            req.lastSeen = gameTime;
            req.ownedDock = ownedDock;
            req.occupiedDocks = occupied;
            req.priority = requestPriority;
            req.vessel = requestVessel;
            if (!req.candidates.equals(candidates)) {
                if (req.assignedDock != null
                        && !candidates.contains(req.assignedDock)) {
                    releaseAssignment(req);
                }
                req.candidates = candidates;
            }
        }
        req.access = reports;
        if(!req.priority.committed()) nextCleanupTick = Math.min(nextCleanupTick, gameTime + REQUEST_TIMEOUT_TICKS + 1);
        if(req.assignedDock != null && !req.priority.committed() && !reachable(req, req.assignedDock)) req.reassignForAccess = true;
        rebalance();
        return req.publishedLease;
    }

    // Retain the callback in the host; callbacks signal changed leases or invalidated access on the owning thread
    public synchronized void listen(RequestKey owner, java.util.function.Consumer<Lease> listener){
        if(owner == null || listener == null) return;
        var previous = listeners.get(owner);
        if(previous == null || previous.get() != listener) listeners.put(owner, new java.lang.ref.WeakReference<>(listener));
    }

    public synchronized Lease lease(RequestKey owner, long tick){
        cleanup(tick);
        DockRequest request = requests.get(owner);
        return request == null || request.publishedLease == null ? Lease.NONE : request.publishedLease;
    }

    // Keep a live request without re-running access checks, assignment or queue publication
    public synchronized boolean touch(RequestKey owner, long tick){
        DockRequest request = requests.get(owner);
        if(request == null) return false;
        request.lastSeen = tick;
        return true;
    }

    public synchronized void observeOccupancy(DockSlot slot, boolean occupied){
        if(slot == null || java.util.Objects.equals(observedOccupancy.get(slot), occupied)) return;
        if(occupied){ observedOccupancy.put(slot, true); rebalance(); }
        else{ vacate(slot); rebalance(); }
    }

    // Caller confirms physical detachment and handoff; the exit hull remains reserved independently
    public synchronized void vacateBerth(RequestKey owner, DockSlot slot, List<AABB> exitBounds, long tick){
        if(shuttingDown || slot == null || owner == null) return;
        clearanceReservations.put(owner, new ClearanceReservation(slot, List.copyOf(exitBounds), tick, false));
        nextCleanupTick = Math.min(nextCleanupTick, tick + REQUEST_TIMEOUT_TICKS + 1);
        vacate(slot);
        rebalance();
    }

    private void vacate(DockSlot slot){
        observedOccupancy.put(slot, false);
        List<RequestKey> departed = new ArrayList<>();
        for(DockRequest request : requests.values()){
            if(request.ownedDock != null && conflicts(slot, request.ownedDock)){
                departed.add(request.requester);
                continue;
            }
            request.occupiedDocks = request.occupiedDocks.stream().filter(value -> !conflicts(slot, value))
                    .collect(java.util.stream.Collectors.toUnmodifiableSet());
            request.access = request.access.entrySet().stream().filter(entry -> !conflicts(slot, entry.getKey()))
                    .collect(java.util.stream.Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));
        }
        for(RequestKey key : departed){ requests.remove(key); notifyLease(key, Lease.NONE); listeners.remove(key); }
    }

    // Changed obstacle poses invalidate only reports which named that obstacle
    public synchronized void invalidateAccess(Collection<UUID> obstacles){
        if(obstacles.isEmpty()) return;
        for(DockRequest request : requests.values()){
            if(request.access.values().stream().noneMatch(report -> report.blocker() != null && obstacles.contains(report.blocker()))) continue;
            // Keep the obstruction until the host measures access again; an invalidated report is not permission to move
            notifyLease(request.requester, request.publishedLease);
        }
    }

    // Lane ownership can change without a ship pose changing
    public synchronized void invalidateDockAccess(UUID dock){
        for(DockRequest request : List.copyOf(requests.values()))
            if(request.candidates.stream().anyMatch(slot -> slot.dockId().equals(dock))) notifyLease(request.requester, request.publishedLease);
    }

    // A changed vessel footprint requires fresh access measurements for each of its request channels
    public synchronized void invalidateRequesterAccess(UUID requester){
        if(requester == null) return;
        for(DockRequest request : List.copyOf(requests.values()))
            if(request.requester.ownerId().equals(requester)) notifyLease(request.requester, request.publishedLease);
    }

    // Only poses named by obstruction reports require live motion checks
    public synchronized Set<UUID> accessBlockers(){
        if(accessBlockers == null){
            Set<UUID> blockers = new HashSet<>();
            for(DockRequest request : requests.values()) for(AccessReport report : request.access.values())
                if(report.blocker() != null) blockers.add(report.blocker());
            accessBlockers = Set.copyOf(blockers);
        }
        return accessBlockers;
    }

    // Publish obstruction feedback without exposing either mod's controller implementation
    public synchronized Map<RequestKey, Map<DockSlot, AccessReport>> accessReports(UUID dockId){
        Map<RequestKey, Map<DockSlot, AccessReport>> res = new HashMap<>();
        for(DockRequest req : requests.values()){
            Map<DockSlot, AccessReport> reports = new HashMap<>();
            req.access.forEach((slot, report) -> { if(slot.dockId().equals(dockId)) reports.put(slot, report); });
            if(!reports.isEmpty()) res.put(req.requester, Map.copyOf(reports));
        }
        return Map.copyOf(res);
    }

    public record AccessReport(boolean reachable, double exitDistance, double approachDistance, @Nullable UUID blocker){
        public AccessReport{
            exitDistance = Double.isFinite(exitDistance) ? Math.max(0, exitDistance) : Double.MAX_VALUE;
            approachDistance = Double.isFinite(approachDistance) ? Math.max(0, approachDistance) : Double.MAX_VALUE;
        }
    }

    // Publish granted berths without exposing mutable requests or queued candidates
    // Copy FIFO order and commitment without exposing mutable scheduler requests to workers
    public synchronized List<com.rieno.gadgetsandgizmos.lib.navigation.FleetSnapshot.QueueEntry> trafficQueue(UUID dockId, long gameTime){
        cleanup(gameTime);
        return publishedQueues.computeIfAbsent(dockId, ignored -> requests.values().stream().filter(req -> req.candidates.stream().anyMatch(slot -> slot.dockId().equals(dockId)))
                .sorted(java.util.Comparator.comparingLong(req -> req.sequence))
                .map(req -> new com.rieno.gadgetsandgizmos.lib.navigation.FleetSnapshot.QueueEntry(req.requester.ownerId(),
                        req.sequence, req.queuedAt, req.assignedDock != null && req.assignedDock.dockId().equals(dockId), req.priority.committed()))
                .toList());
    }

    // Use the same monotonic clock as requests and clearance reservations when publishing a queue
    public List<com.rieno.gadgetsandgizmos.lib.navigation.FleetSnapshot.QueueEntry> trafficQueue(MinecraftServer server, UUID dockId){
        return server == null ? List.of() : trafficQueue(dockId, server.getTickCount());
    }

    public synchronized List<BerthReservation> reservations(UUID dockId, long gameTime){
        cleanup(gameTime);
        List<BerthReservation> res = new ArrayList<>();
        for(DockRequest req : requests.values()){
            DockSlot slot = req.ownedDock == null ? req.assignedDock : req.ownedDock;
            if(slot != null && slot.dockId().equals(dockId)) res.add(new BerthReservation(req.requester, slot, req.vessel,
                    req.ownedDock != null, req.priority.committed()));
        }
        res.sort(Comparator.comparing((BerthReservation val) -> val.owner().ownerId()).thenComparing(val -> val.owner().channel()));
        return List.copyOf(res);
    }

    public record BerthReservation(RequestKey owner, DockSlot slot, VesselEnvelope vessel, boolean occupied, boolean committed){}

    // Update the ship dock scheduler
    public synchronized void heartbeat(UUID requester, long gameTime) {
        heartbeat(RequestKey.primary(requester), RequestPriority.DEFAULT, gameTime);
    }

    // Update the ship dock scheduler
    public synchronized void heartbeat(
            UUID requester,
            RequestPriority priority,
            long gameTime
    ) {
        heartbeat(RequestKey.primary(requester), priority, gameTime);
    }

    // Update one named ship resource channel
    public synchronized void heartbeat(
            RequestKey requester,
            RequestPriority priority,
            long gameTime
    ) {
        if (shuttingDown) {
            return;
        }
        cleanup(gameTime);
        DockRequest req = requests.get(requester);
        if (req != null) {
            req.lastSeen = gameTime;
            RequestPriority next = priority == null ? RequestPriority.DEFAULT : priority;
            if(req.priority.equals(next)) return;
            req.priority = next;
            if(!next.committed()) nextCleanupTick = Math.min(nextCleanupTick, gameTime + REQUEST_TIMEOUT_TICKS + 1);
            rebalance();
        }
    }

    // Release the ship dock scheduler
    public synchronized void release(UUID requester) {
        if (requester == null) {
            return;
        }
        List<RequestKey> owned = requests.keySet().stream()
                .filter(key -> requester.equals(key.ownerId()))
                .toList();
        for (RequestKey key : owned) {
            listeners.remove(key);
            DockRequest req = requests.remove(key);
            if (req != null) {
                releaseAssignment(req);
            }
        }
        if (!owned.isEmpty()) {
            rebalance();
        }
    }

    // Release one named ship resource channel
    public synchronized void release(RequestKey requester) {
        listeners.remove(requester);
        DockRequest req = requests.remove(requester);
        if (req != null) {
            releaseAssignment(req);
            rebalance();
        }
    }

    // Retain physical manoeuvre ownership independently of a schedule or navigation request
    public synchronized void retainClearance(RequestKey owner, DockSlot slot, List<AABB> bounds, long gameTime){
        retainClearance(owner, slot, bounds, gameTime, true);
    }

    public synchronized void retainExitClearance(RequestKey owner, DockSlot slot, List<AABB> bounds, long tick){
        retainClearance(owner, slot, bounds, tick, false);
    }

    private void retainClearance(RequestKey owner, DockSlot slot, List<AABB> bounds, long gameTime, boolean blocksBerth){
        if(shuttingDown || owner == null || slot == null) return;
        ClearanceReservation previous = clearanceReservations.put(owner, new ClearanceReservation(slot, List.copyOf(bounds), gameTime, blocksBerth));
        nextCleanupTick = Math.min(nextCleanupTick, gameTime + REQUEST_TIMEOUT_TICKS + 1);
        if(previous == null || !previous.slot().equals(slot) || previous.blocksBerth() != blocksBerth) rebalance();
        else if(!previous.bounds().equals(bounds)) invalidateAccess(Set.of(owner.ownerId()));
    }

    // Admit one docking manoeuvre only when its hull sweep does not cross another active manoeuvre
    public synchronized boolean tryRetainClearance(RequestKey owner, DockSlot slot, List<AABB> bounds, long gameTime){
        cleanup(gameTime);
        if(shuttingDown || owner == null || slot == null) return false;
        for(var entry : clearanceReservations.entrySet()){
            if(entry.getKey().equals(owner)) continue;
            if(entry.getValue().blocksBerth() && conflicts(slot, entry.getValue().slot()) || bounds.stream().anyMatch(box ->
                    entry.getValue().bounds().stream().anyMatch(box::intersects))) return false;
        }
        retainClearance(owner, slot, bounds, gameTime);
        return true;
    }

    public synchronized void releaseClearance(RequestKey owner){
        if(clearanceReservations.remove(owner) != null) rebalance();
    }

    // Replace this vessel's obsolete reservation only after the caller confirms its current physical berth
    public synchronized void reconcileOccupiedClearance(RequestKey previousOwner, RequestKey owner,
            DockSlot occupiedSlot, List<AABB> occupiedBounds, long gameTime){
        if(shuttingDown || owner == null || occupiedSlot == null) return;
        if(previousOwner != null) clearanceReservations.remove(previousOwner);
        retainClearance(owner, occupiedSlot, occupiedBounds, gameTime);
    }

    // Expose occupied docking sweeps to approach selection and live collision control
    public synchronized List<DockTrafficGeometry.Obstacle> clearanceObstacles(RequestKey owner, long gameTime){
        cleanup(gameTime);
        return clearanceReservations.entrySet().stream().filter(entry -> !entry.getKey().equals(owner))
                .map(entry -> new DockTrafficGeometry.Obstacle(
                        entry.getKey().ownerId(), entry.getValue().bounds())).toList();
    }

    // Remove the dock
    public synchronized void removeDock(UUID dockId) {
        if (dockId == null) {
            return;
        }
        for (DockRequest req : requests.values()) {
            if (req.assignedDock != null && req.assignedDock.dockId().equals(dockId)) {
                releaseAssignment(req);
            }
        }
        for (DockRequest req : requests.values()) {
            req.candidates = req.candidates.stream()
                    .filter(candidate -> !candidate.dockId().equals(dockId))
                    .toList();
            req.occupiedDocks = req.occupiedDocks.stream()
                    .filter(candidate -> !candidate.dockId().equals(dockId))
                    .collect(java.util.stream.Collectors.toUnmodifiableSet());
        }
        nextConnectorOffsets.remove(dockId);
        observedOccupancy.keySet().removeIf(slot -> slot.dockId().equals(dockId));
        clearanceReservations.entrySet().removeIf(entry -> entry.getValue().slot().dockId().equals(dockId));
        rebalance();
    }

    // Clear the shutdown
    private synchronized void clearForShutdown() {
        shuttingDown = true;
        requests.clear();
        clearanceReservations.clear();
        observedOccupancy.clear();
        listeners.clear();
        publishedQueues.clear();
        nextConnectorOffsets.clear();
    }

    // Clean up the ship dock scheduler
    private void cleanup(long gameTime) {
        if(gameTime >= lastCleanupTick && gameTime < nextCleanupTick) return;
        lastCleanupTick = gameTime;
        boolean cleared = clearanceReservations.entrySet().removeIf(entry -> gameTime < entry.getValue().lastSeen()
                || gameTime - entry.getValue().lastSeen() > REQUEST_TIMEOUT_TICKS);
        List<RequestKey> expired = requests.values().stream()
                .filter(req -> !req.priority.committed() && (gameTime < req.lastSeen
                        || gameTime - req.lastSeen > REQUEST_TIMEOUT_TICKS))
                .map(req -> req.requester)
                .toList();
        for (RequestKey requester : expired) {
            notifyLease(requester, Lease.NONE);
            listeners.remove(requester);
            DockRequest req = requests.remove(requester);
            if (req != null) {
                releaseAssignment(req);
            }
        }
        if (!expired.isEmpty() || cleared) {
            rebalance();
        }
        nextCleanupTick = Long.MAX_VALUE;
        for(DockRequest request : requests.values()) if(!request.priority.committed())
            nextCleanupTick = Math.min(nextCleanupTick, request.lastSeen + REQUEST_TIMEOUT_TICKS + 1);
        for(ClearanceReservation reservation : clearanceReservations.values())
            nextCleanupTick = Math.min(nextCleanupTick, reservation.lastSeen() + REQUEST_TIMEOUT_TICKS + 1);
    }

    // Rebalance the ship dock scheduler
    private void rebalance() {
        publishedQueues.clear();
        accessBlockers = null;
        List<DockRequest> ordered = orderedRequests();
        Set<DockSlot> claimedOwnedSlots = new HashSet<>();
        for (DockRequest req : ordered) {
            DockSlot ownedSlot = req.ownedDock != null
                    && req.candidates.contains(req.ownedDock) ? req.ownedDock : null;
            if (ownedSlot == null || claimedOwnedSlots.stream().anyMatch(slot -> conflicts(slot, ownedSlot))) {
                continue;
            }
            claimedOwnedSlots.add(ownedSlot);
            for (RequestKey previousRequester : conflictingAssignments(ownedSlot)) {
                if (previousRequester.equals(req.requester)) {
                    continue;
                }
                DockRequest prev = requests.get(previousRequester);
                if (prev != null) {
                    releaseAssignment(prev);
                }
            }
            if (!ownedSlot.equals(req.assignedDock)) {
                releaseAssignment(req);
                assign(req, ownedSlot);
            }
        }
        for (DockRequest req : ordered) {
            if (req.assignedDock == null) {
                continue;
            }
            boolean requesterOwnsDock = req.assignedDock.equals(req.ownedDock);
            boolean blocked = clearanceHeldByOther(req.assignedDock, req.requester)
                    || isExternallyOccupied(req.assignedDock) && !requesterOwnsDock;
            if (blocked || !req.candidates.contains(req.assignedDock) || !reachable(req, req.assignedDock) && !requesterOwnsDock && !req.priority.committed()
                    || assignmentHeldByOther(req.assignedDock, req.requester)) {
                releaseAssignment(req);
                continue;
            }
            if (!isCommitted(req) && shouldYieldAssignment(req, ordered)) {
                releaseAssignment(req);
            }
        }
        for (DockRequest req : ordered) {
            if (req.assignedDock != null) {
                continue;
            }
            for (DockSlot candidate : assignmentOrder(req)) {
                boolean requesterOwnsDock = candidate.equals(req.ownedDock);
                if (clearanceHeldByOther(candidate, req.requester)
                        || !reachable(req, candidate) && !requesterOwnsDock || assignmentHeldByOther(candidate, req.requester)
                        || isExternallyOccupied(candidate) && !requesterOwnsDock) {
                    continue;
                }
                assign(req, candidate);
                break;
            }
        }
        for(DockRequest request : ordered){
            Lease next = request.assignedDock == null
                    ? new Lease(null, null, queuePosition(request), holdingPlacement(request))
                    : new Lease(request.assignedDock.dockId(), request.assignedDock.connectorKey(), 0, HoldingPlacement.NONE);
            if(next.equals(request.publishedLease)) continue;
            request.publishedLease = next;
            notifyLease(request.requester, next);
        }
    }

    private void notifyLease(RequestKey owner, Lease lease){
        var reference = listeners.get(owner);
        var listener = reference == null ? null : reference.get();
        if(listener != null) listener.accept(lease);
        else if(reference != null) listeners.remove(owner);
    }

    private static boolean reachable(DockRequest req, DockSlot slot){
        AccessReport report = req.access.get(slot);
        return report == null || report.reachable();
    }

    private boolean clearanceHeldByOther(DockSlot slot, RequestKey requester){
        return clearanceReservations.entrySet().stream().anyMatch(entry -> conflicts(slot, entry.getValue().slot())
                && entry.getValue().blocksBerth()
                && !entry.getKey().ownerId().equals(requester.ownerId()));
    }

    private record ClearanceReservation(DockSlot slot, List<AABB> bounds, long lastSeen, boolean blocksBerth){}

    // Prefer the free berth nearest an exit; a blocked assignment asks for a nearer reachable berth
    private List<DockSlot> assignmentOrder(DockRequest req){
        if(req.access.isEmpty()) return assignmentOrder(req.candidates);
        Map<UUID, List<DockSlot>> groups = new java.util.LinkedHashMap<>();
        req.candidates.forEach(slot -> groups.computeIfAbsent(slot.dockId(), ignored -> new ArrayList<>()).add(slot));
        List<DockSlot> res = new ArrayList<>();
        groups.forEach((dock, slots) -> {
            boolean blocked = req.reassignForAccess;
            slots.sort(Comparator.comparingDouble((DockSlot slot) -> {
                AccessReport report = req.access.get(slot);
                return report == null ? Double.MAX_VALUE : blocked ? report.approachDistance() : report.exitDistance();
            }).thenComparingDouble(slot -> {
                AccessReport report = req.access.get(slot);
                return report == null ? Double.MAX_VALUE : blocked ? report.exitDistance() : report.approachDistance();
            }));
            res.addAll(slots);
        });
        return res;
    }

    // Check if the externally is occupied
    private boolean isExternallyOccupied(DockSlot candidate) {
        return observedOccupancy.entrySet().stream().anyMatch(entry -> entry.getValue() && conflicts(candidate, entry.getKey()))
                || requests.values().stream()
                .flatMap(req -> req.occupiedDocks.stream())
                .anyMatch(occupied -> conflicts(candidate, occupied) && !Boolean.FALSE.equals(observedOccupancy.get(occupied)));
    }

    // Check if another requester holds the assignment
    private boolean assignmentHeldByOther(DockSlot candidate, RequestKey requester) {
        return requests.values().stream()
                .filter(req -> !req.requester.equals(requester))
                .map(req -> req.assignedDock)
                .anyMatch(assigned -> assigned != null && conflicts(candidate, assigned));
    }

    // Get the conflicting assignments
    private Set<RequestKey> conflictingAssignments(DockSlot candidate) {
        Set<RequestKey> owners = new HashSet<>();
        for (DockRequest req : requests.values()) {
            if (req.assignedDock != null && conflicts(candidate, req.assignedDock)) {
                owners.add(req.requester);
            }
        }
        return owners;
    }

    // Check if the dock slots conflict
    private static boolean conflicts(DockSlot first, DockSlot second) {
        if (first.connectorKey() != null && second.connectorKey() != null) {
            return first.connectorKey().equals(second.connectorKey());
        }
        return first.dockId().equals(second.dockId());
    }

    // Queue the position
    private int queuePosition(DockRequest target) {
        int pos = 1;
        for (DockRequest req : orderedRequests()) {
            if (req == target) {
                return pos;
            }
            if (req.assignedDock != null && !req.assignedDock.equals(target.assignedDock)
                    && target.candidates.stream().anyMatch(targetCandidate ->
                    conflicts(req.assignedDock, targetCandidate))) {
                pos++;
            } else if (req.assignedDock == null && req.candidates.stream()
                    .anyMatch(candidate -> target.candidates.stream().anyMatch(targetCandidate ->
                            conflicts(candidate, targetCandidate)))) {
                pos++;
            }
        }
        return pos;
    }

    // Get the size-aware holding placement
    private HoldingPlacement holdingPlacement(DockRequest target) {
        List<DockRequest> related = orderedRequests().stream()
                .filter(req -> requestsConflict(req, target))
                .toList();
        double radius = related.stream()
                .map(req -> req.vessel)
                .mapToDouble(VesselEnvelope::horizontalRadius)
                .max().orElse(target.vessel.horizontalRadius());
        double height = related.stream()
                .map(req -> req.vessel)
                .mapToDouble(VesselEnvelope::height)
                .max().orElse(target.vessel.height());
        int slot = Math.max(0, queuePosition(target) - 1);
        int row = slot / 2;
        int lane = slot % 2 == 0 ? -1 : 1;
        double horizontalSpacing = Math.max(8.0D, radius * 2.0D + 4.0D);
        double verticalSpacing = Math.max(4.0D, height + 2.0D);
        return new HoldingPlacement(
                12.0D + radius + row * horizontalSpacing,
                lane * horizontalSpacing,
                row * verticalSpacing);
    }

    // Check if two requests compete for any resource
    private static boolean requestsConflict(DockRequest first, DockRequest second) {
        return first.candidates.stream().anyMatch(firstCandidate ->
                second.candidates.stream().anyMatch(secondCandidate ->
                        conflicts(firstCandidate, secondCandidate)));
    }

    // Find the nearest horizontal point on any retained route.
    private static RouteClearance nearestRoute(
            Vec3 position,
            Collection<List<Vec3>> routes
    ) {
        RouteClearance selected = RouteClearance.none();
        for (List<Vec3> route : routes) {
            if (route == null || route.isEmpty()) continue;
            Vec3 previous = finite(route.getFirst());
            if (route.size() == 1) {
                double distance = horizontal(position.subtract(previous)).length();
                if (distance < selected.distance()) {
                    selected = new RouteClearance(
                            previous, Vec3.ZERO, distance, true);
                }
                continue;
            }
            for (int index = 1; index < route.size(); index++) {
                Vec3 next = finite(route.get(index));
                Vec3 segment = horizontal(next.subtract(previous));
                double lengthSqr = segment.lengthSqr();
                double progress = lengthSqr <= 1.0E-12D ? 1.0D
                        : Math.max(0.0D, Math.min(1.0D,
                        horizontal(position.subtract(previous)).dot(segment) / lengthSqr));
                Vec3 projection = previous.add(next.subtract(previous).scale(progress));
                double distance = horizontal(position.subtract(projection)).length();
                if (distance < selected.distance()) {
                    selected = new RouteClearance(
                            projection,
                            lengthSqr <= 1.0E-12D ? Vec3.ZERO : segment.normalize(),
                            distance, true);
                }
                previous = next;
            }
        }
        return selected;
    }

    private static Vec3 finite(Vec3 value) {
        return value != null && Double.isFinite(value.x)
                && Double.isFinite(value.y) && Double.isFinite(value.z)
                ? value : Vec3.ZERO;
    }

    private static Vec3 horizontal(Vec3 value) {
        Vec3 safe = finite(value);
        return new Vec3(safe.x, 0.0D, safe.z);
    }

    private static Vec3 horizontalUnit(Vec3 value, Vec3 fallback) {
        Vec3 safe = horizontal(value);
        if (safe.lengthSqr() > 1.0E-12D) return safe.normalize();
        safe = horizontal(fallback);
        return safe.lengthSqr() > 1.0E-12D
                ? safe.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
    }

    // Get the ordered requests
    private List<DockRequest> orderedRequests() {
        List<DockRequest> ordered = new ArrayList<>(requests.values());
        ordered.sort(Comparator
                .comparing((DockRequest req) -> !isCommitted(req))
                .thenComparing(req -> !req.priority.readyToDock())
                .thenComparingDouble(req -> req.priority.distanceBlocks())
                .thenComparingLong(req -> req.sequence)
                .thenComparingLong(req -> req.priority.etaTicks() < 0
                        ? Long.MAX_VALUE : req.priority.etaTicks())
                .thenComparing(req -> req.requester.ownerId())
                .thenComparing(req -> req.requester.channel()));
        return ordered;
    }

    // Check if this is committed
    private boolean isCommitted(DockRequest req) {
        return req.ownedDock != null || req.priority.committed();
    }

    // Check if this should yield assignment
    private boolean shouldYieldAssignment(DockRequest req, List<DockRequest> ordered) {
        int requestIndex = ordered.indexOf(req);
        if (requestIndex < 0) {
            return false;
        }
        for (int idx = 0; idx < requestIndex; idx++) {
            DockRequest earlier = ordered.get(idx);
            if (earlier.assignedDock != null && !conflicts(
                    earlier.assignedDock, req.assignedDock)) {
                continue;
            }
            if (earlier.assignedDock == null
                    && hasAvailableAlternative(earlier, req.assignedDock)) {
                continue;
            }
            if (earlier.candidates.stream().anyMatch(candidate -> reachable(earlier, candidate)
                    && conflicts(candidate, req.assignedDock))) {
                return true;
            }
        }
        return false;
    }

    // Check if this has available alternative
    private boolean hasAvailableAlternative(DockRequest req, DockSlot blockedSlot) {
        return req.candidates.stream()
                .filter(candidate -> reachable(req, candidate))
                .filter(candidate -> !conflicts(candidate, blockedSlot))
                .anyMatch(candidate -> !assignmentHeldByOther(candidate, req.requester)
                        && (!isExternallyOccupied(candidate)
                        || candidate.equals(req.ownedDock)));
    }

    // Get the assignment order
    private List<DockSlot> assignmentOrder(List<DockSlot> candidates) {
        if (candidates == null || candidates.size() < 2) {
            return candidates == null ? List.of() : candidates;
        }
        Map<UUID, List<DockSlot>> byDock = new java.util.LinkedHashMap<>();
        for (DockSlot candidate : candidates) {
            byDock.computeIfAbsent(candidate.dockId(), ignored -> new ArrayList<>())
                    .add(candidate);
        }
        List<DockSlot> ordered = new ArrayList<>(candidates.size());
        for (Map.Entry<UUID, List<DockSlot>> entry : byDock.entrySet()) {
            List<DockSlot> dockSlots = entry.getValue();
            int offset = Math.floorMod(
                    nextConnectorOffsets.getOrDefault(entry.getKey(), 0), dockSlots.size());
            for (int idx = 0; idx < dockSlots.size(); idx++) {
                ordered.add(dockSlots.get((offset + idx) % dockSlots.size()));
            }
        }
        return ordered;
    }

    // Assign the ship dock scheduler
    private void assign(DockRequest req, DockSlot dock) {
        req.assignedDock = dock;
        List<DockSlot> matching = req.candidates.stream()
                .filter(candidate -> candidate.dockId().equals(dock.dockId()))
                .toList();
        int assignedIndex = matching.indexOf(dock);
        if (matching.size() > 1 && assignedIndex >= 0) {
            nextConnectorOffsets.put(dock.dockId(),
                    Math.floorMod(assignedIndex + 1, matching.size()));
        }
    }

    // Release the assignment
    private void releaseAssignment(DockRequest req) {
        if (req.assignedDock != null) {
            req.assignedDock = null;
        }
    }

    // Store the dock slot
    public record DockSlot(UUID dockId, @Nullable String connectorKey) {
        // Initialize the dock slot
        public DockSlot {
            if (dockId == null) {
                throw new IllegalArgumentException("Dock id is required");
            }
            connectorKey = connectorKey == null || connectorKey.isBlank() ? null : connectorKey;
        }

        // Create a named resource slot
        public static DockSlot resource(UUID dockId, String resourceKey) {
            return new DockSlot(dockId, resourceKey);
        }

        // Get the generic resource key
        public @Nullable String resourceKey() {
            return connectorKey;
        }
    }

    // Identify one independent reservation channel owned by a ship
    public record RequestKey(UUID ownerId, String channel) {
        private static final String PRIMARY_CHANNEL = "dock";

        // Initialize the request key
        public RequestKey {
            if (ownerId == null) {
                throw new IllegalArgumentException("Owner id is required");
            }
            channel = channel == null || channel.isBlank() ? PRIMARY_CHANNEL : channel.trim();
        }

        // Create the primary request key
        public static RequestKey primary(UUID ownerId) {
            return ownerId == null ? null : new RequestKey(ownerId, PRIMARY_CHANNEL);
        }
    }

    // Store the conservative vessel envelope used for berths and queue spacing
    public record VesselEnvelope(double horizontalRadius, double height, double bottomOffset) {
        private static final VesselEnvelope DEFAULT = new VesselEnvelope(1.0D, 1.0D, 0.5D);

        // Initialize the vessel envelope
        public VesselEnvelope {
            horizontalRadius = finitePositive(horizontalRadius, 1.0D);
            height = finitePositive(height, 1.0D);
            bottomOffset = Double.isFinite(bottomOffset)
                    ? Math.max(0.0D, bottomOffset) : height * 0.5D;
        }

        // Forecast an upright vessel extending outward from its docking connector
        public AABB dockingBounds(Vec3 connectorTip, Vec3 outward){
            Vec3 centre = connectorTip.add(outward.normalize().scale(horizontalRadius));
            return new AABB(-horizontalRadius, -bottomOffset, -horizontalRadius,
                    horizontalRadius, height - bottomOffset, horizontalRadius).move(centre);
        }

        // Check if this vessel fits inside an axis-aligned zone
        public boolean fits(double width, double zoneHeight, double depth, double clearance) {
            double margin = Double.isFinite(clearance) ? Math.max(0.0D, clearance) : 0.0D;
            double diameter = horizontalRadius * 2.0D + margin * 2.0D;
            return Double.isFinite(width) && Double.isFinite(zoneHeight)
                    && Double.isFinite(depth) && width >= diameter && depth >= diameter
                    && zoneHeight + 1.0E-6D >= height + margin * 2.0D;
        }

        // Check if this vessel fits inside a horizontal berth footprint
        public boolean fitsFootprint(double width, double depth, double clearance) {
            double margin = Double.isFinite(clearance) ? Math.max(0.0D, clearance) : 0.0D;
            double diameter = horizontalRadius * 2.0D + margin * 2.0D;
            return Double.isFinite(width) && Double.isFinite(depth)
                    && width >= diameter && depth >= diameter;
        }

        // Normalize one positive finite value
        private static double finitePositive(double val, double fallback) {
            return Double.isFinite(val) ? Math.max(0.01D, val) : fallback;
        }
    }

    // Store offsets from a dock approach to a safe queue location
    public record HoldingPlacement(double outward, double lateral, double vertical) {
        private static final HoldingPlacement NONE = new HoldingPlacement(0.0D, 0.0D, 0.0D);

        // Initialize the holding placement
        public HoldingPlacement {
            outward = Double.isFinite(outward) ? Math.max(0.0D, outward) : 0.0D;
            lateral = Double.isFinite(lateral) ? lateral : 0.0D;
            vertical = Double.isFinite(vertical) ? Math.max(0.0D, vertical) : 0.0D;
        }
    }

    // Store one nearest route point used only to clear a holding location.
    private record RouteClearance(
            Vec3 position,
            Vec3 direction,
            double distance,
            boolean found
    ) {
        private static RouteClearance none() {
            return new RouteClearance(
                    Vec3.ZERO, Vec3.ZERO, Double.POSITIVE_INFINITY, false);
        }
    }

    // Store the request priority
    public record RequestPriority(
            double distanceBlocks,
            long etaTicks,
            boolean committed
    ) {
        private static final RequestPriority DEFAULT =
                new RequestPriority(Double.POSITIVE_INFINITY, -1L, false);

        // Initialize the request priority
        public RequestPriority {
            distanceBlocks = Double.isFinite(distanceBlocks)
                    ? Math.max(0.0D, distanceBlocks) : Double.POSITIVE_INFINITY;
            etaTicks = Math.max(-1L, etaTicks);
        }

        // Check if this is ready to dock
        public boolean readyToDock() {
            return committed || distanceBlocks <= ARRIVAL_READY_DISTANCE
                    || etaTicks >= 0L && etaTicks <= ARRIVAL_READY_ETA_TICKS;
        }
    }

    // Store the lease
    public record Lease(
            @Nullable UUID dockId,
            @Nullable String connectorKey,
            int queuePosition,
            HoldingPlacement holdingPlacement
    ) {
        private static final Lease NONE = new Lease(
                null, null, 0, HoldingPlacement.NONE);

        // Initialize the lease
        public Lease {
            queuePosition = Math.max(0, queuePosition);
            holdingPlacement = holdingPlacement == null
                    ? HoldingPlacement.NONE : holdingPlacement;
        }

        // Initialize the lease
        public Lease(@Nullable UUID dockId, @Nullable String connectorKey, int queuePosition) {
            this(dockId, connectorKey, queuePosition, HoldingPlacement.NONE);
        }

        // Initialize the lease
        public Lease(@Nullable UUID dockId, int queuePosition) {
            this(dockId, null, queuePosition, HoldingPlacement.NONE);
        }

        // Get the generic resource key
        public @Nullable String resourceKey() {
            return connectorKey;
        }

        // Check if the dock assignment was granted
        public boolean granted() {
            return dockId != null;
        }
    }

    // Handle the dock request
    private static final class DockRequest {
        // Requester
        private final RequestKey requester;
        // Sequence
        private final long sequence;
        // Tracked candidates
        private List<DockSlot> candidates;
        private Map<DockSlot, AccessReport> access = Map.of();
        private boolean reassignForAccess;
        // Tracked occupied docks
        private Set<DockSlot> occupiedDocks;
        // Current owned dock
        private @Nullable DockSlot ownedDock;
        // Current priority
        private RequestPriority priority;
        // Vessel envelope
        private VesselEnvelope vessel;
        // Last seen
        private long lastSeen;
        // Queue time
        private final long queuedAt;
        // Current assigned dock
        private @Nullable DockSlot assignedDock;
        private Lease publishedLease;

        // Initialize the dock request
        private DockRequest(
                RequestKey requester,
                long sequence,
                List<DockSlot> candidates,
                Set<DockSlot> occupiedDocks,
                @Nullable DockSlot ownedDock,
                RequestPriority priority,
                VesselEnvelope vessel,
                long lastSeen,
                long queuedAt
        ) {
            this.requester = requester;
            this.sequence = sequence;
            this.candidates = candidates;
            this.occupiedDocks = occupiedDocks;
            this.ownedDock = ownedDock;
            this.priority = priority;
            this.vessel = vessel;
            this.lastSeen = lastSeen;
            this.queuedAt = queuedAt;
        }
    }
}
