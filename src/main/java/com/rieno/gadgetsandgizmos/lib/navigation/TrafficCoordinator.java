package com.rieno.gadgetsandgizmos.lib.navigation;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.rieno.gadgetsandgizmos.lib.physics.SubLevelParticleOcclusion;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Share right-of-way and verified moves which clear a blocked vehicle's route
public final class TrafficCoordinator{
/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        CONSTANTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

    // Default ticks a yielding vehicle waits on a stalled right-of-way holder before it may find its own way around
    public static final long DEFAULT_STANDOFF_RELEASE_TICKS = 60L;
    // Default ticks a released vehicle keeps right-of-way while it clears the standoff
    public static final long DEFAULT_STANDOFF_RELEASE_DURATION = 200L;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        DEFAULTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

    public enum Action{ FOLLOW, WAIT, MOVE_ASIDE }
    public enum Clearance{ CLEAR, BLOCKED, PENDING }
    public interface EscapeProbe{
        Clearance test(UUID vehicleId, Vec3 start, Vec3 target);
    }
    // Progress belongs to the authored lane, so a lead ship keeps its place while moving around a blocker
    public record Lane(String id, double progress){
        public Lane{ java.util.Objects.requireNonNull(id); progress = Double.isFinite(progress) ? progress : 0; }
    }
    public record Vehicle(RouteTrafficPriority.Participant participant, boolean movable, boolean blocked, boolean reroutable, Lane lane){
        public Vehicle(RouteTrafficPriority.Participant participant, boolean movable, boolean blocked, boolean reroutable){
            this(participant, movable, blocked, reroutable, null);
        }
        public Vehicle(RouteTrafficPriority.Participant participant, boolean movable, boolean blocked){ this(participant, movable, blocked, true); }
    }
    public record Motion(Vec3 start, Vec3 target, UUID clearingFor, long startedTick){}
    public record Directive(RouteTrafficPriority.Decision traffic, Action action, Motion motion){
        public static final Directive CLEAR = new Directive(RouteTrafficPriority.Decision.clear(), Action.FOLLOW, null);
        public boolean managed(){ return action != Action.FOLLOW; }
    }

    private final Map<UUID, Progress> progress = new HashMap<>();
    private final Map<UUID, Motion> motions = new LinkedHashMap<>();
    private final Map<UUID, Attempt> attempts = new HashMap<>();
    private final Map<UUID, Long> leaderCooldown = new HashMap<>();
    // Yielding vehicles released from a standoff, mapped to the tick their release expires
    private final Map<UUID, Long> released = new HashMap<>();
    private Map<UUID, Directive> directives = Map.of();
    private long frameTick = Long.MIN_VALUE;
    private java.util.Set<UUID> laneFollowers = java.util.Set.of();
    private long standoffReleaseTicks = DEFAULT_STANDOFF_RELEASE_TICKS;
    private long standoffReleaseDuration = DEFAULT_STANDOFF_RELEASE_DURATION;
    private static final java.util.concurrent.ThreadPoolExecutor WORKERS = new java.util.concurrent.ThreadPoolExecutor(
            2, 2, 30, java.util.concurrent.TimeUnit.SECONDS, new java.util.concurrent.ArrayBlockingQueue<>(64), task -> {
                Thread thread = new Thread(task, "Gadgets-Fleet-Planner");
                thread.setDaemon(true);
                return thread;
            }, new java.util.concurrent.ThreadPoolExecutor.AbortPolicy());
    private java.util.concurrent.Future<WorkerFrame> pending;
    private TrafficCoordinator worker;
    private final java.util.Set<UUID> invalidated = new java.util.HashSet<>();
    private final Map<UUID, Bypass> bypasses = new HashMap<>();
    private FleetSnapshot snapshot;
    private Map<UUID, UUID> refuelTargets = Map.of();
    private long publishedTick = Long.MIN_VALUE;
    private boolean asynchronous;
    private final java.util.ArrayDeque<ClearanceRequest> liveRequests = new java.util.ArrayDeque<>();
    private final Map<ClearanceRequest, VerifiedClearance> verifiedClearance = new LinkedHashMap<>();
    private final java.util.Set<ClearanceRequest> requestedClearance = new java.util.LinkedHashSet<>();

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        FUNCTIONS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

    public long frameTick(){ return frameTick; }

    // Set how long a standoff lasts before the yielding vehicle is released, and how long that release holds
    public void setStandoffTiming(long releaseTicks, long durationTicks){
        standoffReleaseTicks = Math.max(1L, releaseTicks);
        standoffReleaseDuration = Math.max(1L, durationTicks);
    }
    public Directive directive(UUID id){
        return id == null || asynchronous && (snapshot == null || !snapshot.telemetry().containsKey(id)
                || publishedTick == Long.MIN_VALUE || frameTick - publishedTick > 20)
                ? Directive.CLEAR : directives.getOrDefault(id, Directive.CLEAR);
    }
    // Only the first vehicle on an authored lane may choose an independent bypass
    public boolean mayBypass(UUID id){ return id != null && !laneFollowers.contains(id); }

    public FleetSnapshot snapshot(){ return snapshot; }
    public UUID refuelingTarget(UUID id){ return asynchronous && frameTick - publishedTick > 20 ? null : refuelTargets.get(id); }

    public Map<String, List<UUID>> laneQueues(){
        if(snapshot == null) return Map.of();
        Map<String, List<Vehicle>> lanes = new LinkedHashMap<>();
        for(Vehicle vehicle : snapshot.vehicles()) if(vehicle.lane() != null)
            lanes.computeIfAbsent(vehicle.lane().id(), ignored -> new ArrayList<>()).add(vehicle);
        Map<String, List<UUID>> result = new LinkedHashMap<>();
        lanes.forEach((id, vehicles) -> result.put(id, vehicles.stream()
                .sorted(Comparator.comparingDouble((Vehicle vehicle) -> vehicle.lane().progress()).reversed()
                        .thenComparing(vehicle -> vehicle.participant().vehicleId()))
                .map(vehicle -> vehicle.participant().vehicleId()).toList()));
        return Map.copyOf(result);
    }

    // Coalesce busy frames and publish completed jobs without ever waiting on the server thread
    public void updateAsync(FleetSnapshot next, RouteTrafficPriority.Settings settings){
        updateAsync(next, settings, null);
    }

    // Run at most one bounded exact probe on the calling game thread when coarse terrain cannot prove an escape clear
    public void updateAsync(FleetSnapshot next, RouteTrafficPriority.Settings settings, EscapeProbe exactProbe){
        asynchronous = true;
        if(frameTick == next.tick()) return;
        frameTick = next.tick();
        snapshot = next;
        if(pending != null && pending.isDone()){
            try{
                WorkerFrame frame = pending.get();
                if(next.tick() >= frame.tick() && next.tick() - frame.tick() <= 20){
                    directives = frame.directives();
                    laneFollowers = frame.followers();
                    refuelTargets = frame.refuelTargets();
                    for(ClearanceRequest request : frame.clearanceRequests()){
                        if(!verifiedClearance.containsKey(request) && !liveRequests.contains(request)) liveRequests.addLast(request);
                    }
                    publishedTick = frame.tick();
                }
            }catch(java.util.concurrent.ExecutionException ex){
                System.getLogger(TrafficCoordinator.class.getName()).log(System.Logger.Level.WARNING, "Fleet planning failed", ex.getCause());
                worker = null;
                directives = Map.of();
            }catch(InterruptedException ex){ Thread.currentThread().interrupt(); }
            pending = null;
        }
        verifiedClearance.entrySet().removeIf(entry -> next.tick() < entry.getValue().tick()
                || next.tick() - entry.getValue().tick() > 40 || invalidated.contains(entry.getKey().vehicleId())
                || staleRequest(next, entry.getKey()));
        liveRequests.removeIf(request -> staleRequest(next, request));
        while(liveRequests.size() > 128) liveRequests.removeFirst();
        if(exactProbe != null && !liveRequests.isEmpty()){
            ClearanceRequest request = liveRequests.removeFirst();
            Clearance result = exactProbe.test(request.vehicleId(), request.start(), request.target());
            if(result == Clearance.PENDING) liveRequests.addLast(request);
            else verifiedClearance.put(request, new VerifiedClearance(next.tick(), result));
        }
        while(verifiedClearance.size() > 128) verifiedClearance.remove(verifiedClearance.keySet().iterator().next());
        if(pending != null) return;
        if(worker == null) worker = new TrafficCoordinator();
        TrafficCoordinator planner = worker;
        long releaseTicks = standoffReleaseTicks, durationTicks = standoffReleaseDuration;
        java.util.Set<UUID> rejected = java.util.Set.copyOf(invalidated);
        Map<ClearanceRequest, VerifiedClearance> verified = Map.copyOf(verifiedClearance);
        boolean verifyUnknown = exactProbe != null;
        try{
            pending = WORKERS.submit(() -> {
                planner.setStandoffTiming(releaseTicks, durationTicks);
                rejected.forEach(id -> { planner.invalidate(id, next.tick()); planner.bypasses.remove(id); });
                return planner.planSnapshot(next, settings, verified, verifyUnknown);
            });
            invalidated.clear();
        }catch(java.util.concurrent.RejectedExecutionException ignored){
            // A saturated pool retries with fresh telemetry on the next tick
        }
    }

    public void close(){
        if(pending != null) pending.cancel(true);
        pending = null;
        snapshot = null;
        directives = Map.of();
        refuelTargets = Map.of();
        liveRequests.clear();
        verifiedClearance.clear();
        requestedClearance.clear();
    }

    private WorkerFrame planSnapshot(FleetSnapshot frame, RouteTrafficPriority.Settings settings){
        return planSnapshot(frame, settings, Map.of(), false);
    }

    private WorkerFrame planSnapshot(FleetSnapshot frame, RouteTrafficPriority.Settings settings,
            Map<ClearanceRequest, VerifiedClearance> verified, boolean verifyUnknown){
        requestedClearance.clear();
        Map<UUID, Vehicle> fleet = new LinkedHashMap<>();
        frame.vehicles().forEach(vehicle -> fleet.put(vehicle.participant().vehicleId(), vehicle));
        update(frame.tick(), frame.vehicles(), settings, (id, start, target) -> {
            var telemetry = frame.telemetry().get(id);
            Vehicle vehicle = fleet.get(id);
            if(telemetry == null || vehicle == null) return Clearance.BLOCKED;
            if(SurveyNavigation.clear(frame.surveys().get(id), vehicle.participant().hull(),
                    telemetry.ownedBodies(), start, target, vehicle.participant().expectedSpeed())) return Clearance.CLEAR;
            if(!verifyUnknown) return Clearance.BLOCKED;
            ClearanceRequest request = new ClearanceRequest(id, start, target);
            VerifiedClearance result = verified.get(request);
            if(result != null) return result.clearance();
            requestedClearance.add(request);
            return Clearance.PENDING;
        });
        Map<UUID, Directive> result = new LinkedHashMap<>(directives);
        // Berth commitments win merge conflicts; equal commitments keep the scheduler's FIFO sequence
        Map<UUID, Long> dockPriority = new HashMap<>();
        for(var dock : frame.docks()) for(var entry : dock.queue()){
            if(entry.assigned() || entry.committed()) dockPriority.merge(entry.vehicleId(), entry.sequence(), Math::min);
        }
        for(var entry : new ArrayList<>(result.entrySet())){
            Directive directive = entry.getValue();
            UUID other = directive.traffic().otherVehicleId();
            if(other == null || directive.managed() || directive.traffic().encounter() == RouteTrafficPriority.Encounter.SAME_DIRECTION) continue;
            long ownPriority = dockPriority.getOrDefault(entry.getKey(), Long.MAX_VALUE);
            long otherPriority = dockPriority.getOrDefault(other, Long.MAX_VALUE);
            // Berth priority must not reinstate a yield that deadlock recovery has already released
            if(ownPriority == otherPriority || released.containsKey(entry.getKey()) || released.containsKey(other)) continue;
            var decision = directive.traffic();
            result.put(entry.getKey(), new Directive(new RouteTrafficPriority.Decision(decision.conflict(), ownPriority > otherPriority,
                    other, decision.encounter(), decision.conflictPosition(), decision.distanceToConflict(), decision.otherDistanceToConflict(),
                    decision.routeSeparation(), decision.yieldDistance()), directive.action(), directive.motion()));
        }
        Map<UUID, UUID> fuelTargets = new LinkedHashMap<>();
        List<DockTrafficGeometry.Movement> reservations = new ArrayList<>();
        for(var entry : result.entrySet()) if(entry.getValue().motion() != null && fleet.containsKey(entry.getKey())){
            var participant = fleet.get(entry.getKey()).participant();
            reservations.add(new DockTrafficGeometry.Movement(entry.getKey(), List.of(participant.position(), entry.getValue().motion().target()), participant.hull(), 2));
        }
        bypasses.keySet().retainAll(fleet.keySet());
        for(var vehicle : fleet.values().stream().sorted(Comparator.comparingLong((Vehicle value) -> dockPriority.getOrDefault(value.participant().vehicleId(), Long.MAX_VALUE))
                .thenComparing(value -> value.participant().vehicleId())).toList()){
            if(Thread.currentThread().isInterrupted()) break;
            UUID id = vehicle.participant().vehicleId();
            var telemetry = frame.telemetry().get(id);
            if(telemetry == null) continue;
            if(!telemetry.fuel().infinite() && (telemetry.fuel().ratio() <= 0.25D
                    || !telemetry.fuel().canReach(telemetry.position().distanceTo(telemetry.destination()), Math.max(1, vehicle.participant().expectedSpeed())))){
                var dock = SurveyNavigation.refuelingDock(frame, id);
                if(dock != null) fuelTargets.put(id, dock.id());
            }
            if(!vehicle.movable() || !vehicle.reroutable() || vehicle.lane() != null
                    || vehicle.participant().mode() == SablePathfinder.RouteMode.GROUND){ bypasses.remove(id); continue; }
            Directive directive = result.get(id);
            if(directive != null && directive.managed()) continue;
            var survey = frame.surveys().get(id);
            if(survey == null) continue;
            Bypass bypass = bypasses.get(id);
            if(bypass != null && (bypass.progress().stalled(frame.tick(), 200) || bypass.destination().distanceTo(telemetry.destination()) > 8)){
                bypasses.remove(id); bypass = null;
            }
            if(bypass != null){
                List<Vec3> remaining = new ArrayList<>(bypass.points());
                while(!remaining.isEmpty() && telemetry.position().distanceTo(remaining.getFirst()) <= 2) remaining.removeFirst();
                List<Vec3> corridor = new ArrayList<>(); corridor.add(telemetry.position()); corridor.addAll(remaining);
                if(remaining.isEmpty() || !SurveyNavigation.clear(survey, vehicle.participant().hull(), telemetry.ownedBodies(),
                        telemetry.position(), remaining.getFirst(), vehicle.participant().expectedSpeed())
                        || !SurveyNavigation.reservedClear(id, corridor, vehicle.participant().hull(), reservations)){
                    bypasses.remove(id); bypass = null;
                }else{
                    bypass = new Bypass(bypass.tick(), bypass.destination(), List.copyOf(remaining),
                            bypass.progress().advance(frame.tick(), ManeuverProgress.remaining(telemetry.position(), remaining)));
                    bypasses.put(id, bypass);
                }
            }
            boolean conflict = directive != null && directive.traffic().conflict()
                    && directive.traffic().encounter() != RouteTrafficPriority.Encounter.SAME_DIRECTION;
            // Terrain steering belongs to the vehicle's navigation planner; MOVE_ASIDE is a slow traffic manoeuvre
            if(bypass == null && conflict){
                List<Vec3> points = SurveyNavigation.bypass(survey, vehicle, telemetry, frame.vehicles(), frame.minimumCruiseHeight(), reservations);
                if(!points.isEmpty()){
                    bypass = new Bypass(frame.tick(), telemetry.destination(), points,
                            new ManeuverProgress(frame.tick(), ManeuverProgress.remaining(telemetry.position(), points)));
                    bypasses.put(id, bypass);
                }
            }
            if(bypass != null){
                result.put(id, new Directive(directive == null ? RouteTrafficPriority.Decision.clear() : directive.traffic(),
                        Action.MOVE_ASIDE, new Motion(telemetry.position(), bypass.points().getFirst(), id, bypass.tick())));
                List<Vec3> corridor = new ArrayList<>(); corridor.add(telemetry.position()); corridor.addAll(bypass.points());
                reservations.add(new DockTrafficGeometry.Movement(id, corridor, vehicle.participant().hull(), 2));
            }
        }
        return new WorkerFrame(frame.tick(), Map.copyOf(result), laneFollowers, Map.copyOf(fuelTargets), List.copyOf(requestedClearance));
    }

    private record Bypass(long tick, Vec3 destination, List<Vec3> points, ManeuverProgress progress){}
    private record ClearanceRequest(UUID vehicleId, Vec3 start, Vec3 target){}
    private record VerifiedClearance(long tick, Clearance clearance){}
    private record WorkerFrame(long tick, Map<UUID, Directive> directives, java.util.Set<UUID> followers,
            Map<UUID, UUID> refuelTargets, List<ClearanceRequest> clearanceRequests){}

    private static boolean staleRequest(FleetSnapshot frame, ClearanceRequest request){
        var current = frame.telemetry().get(request.vehicleId());
        return current == null || current.position().distanceToSqr(request.start()) > 1.0D;
    }

    // Probe at most one escape per frame and keep accepted targets through the passing manoeuvre
    public void update(long tick, Collection<Vehicle> vehicles, RouteTrafficPriority.Settings settings, EscapeProbe probe){
        if(frameTick == tick) return;
        frameTick = tick;
        Map<UUID, Vehicle> fleet = new LinkedHashMap<>();
        if(vehicles != null) for(Vehicle vehicle : vehicles){
            if(vehicle != null && vehicle.participant() != null) fleet.put(vehicle.participant().vehicleId(), vehicle);
        }
        Map<String, Vehicle> laneLeaders = new HashMap<>();
        for(Vehicle vehicle : fleet.values()) if(vehicle.lane() != null){
            laneLeaders.merge(vehicle.lane().id(), vehicle, (first, second) ->
                    first.lane().progress() > second.lane().progress()
                    || first.lane().progress() == second.lane().progress()
                    && first.participant().vehicleId().compareTo(second.participant().vehicleId()) < 0 ? first : second);
        }
        java.util.Set<UUID> followers = new java.util.HashSet<>();
        for(Vehicle vehicle : fleet.values()) if(vehicle.lane() != null
                && laneLeaders.get(vehicle.lane().id()) != vehicle) followers.add(vehicle.participant().vehicleId());
        laneFollowers = java.util.Set.copyOf(followers);
        // Authored lanes own their ordered bypass and merge; free-space escape targets must not detach them
        motions.keySet().removeIf(id -> followers.contains(id) || fleet.containsKey(id)
                && (!fleet.get(id).movable() || fleet.get(id).lane() != null));
        progress.keySet().retainAll(fleet.keySet());
        attempts.keySet().retainAll(fleet.keySet());
        leaderCooldown.keySet().retainAll(fleet.keySet());
        released.keySet().retainAll(fleet.keySet());
        released.values().removeIf(until -> until <= tick);
        for(var entry : fleet.entrySet()){
            Vec3 pos = entry.getValue().participant().position();
            Progress prev = progress.get(entry.getKey());
            if(prev == null || tick < prev.since || pos.distanceToSqr(prev.position) > 0.25D)
                progress.put(entry.getKey(), new Progress(pos, tick));
        }
        releasePassedMotions(fleet, tick);
        motions.entrySet().removeIf(entry -> !escapeClear(fleet.get(entry.getKey()).participant(), entry.getValue().target(),
                entry.getValue().clearingFor(), fleet));
        List<RouteTrafficPriority.Participant> traffic = new ArrayList<>();
        for(var entry : fleet.entrySet()){
            var participant = entry.getValue().participant();
            Motion motion = motions.get(entry.getKey());
            if(motion != null) participant = new RouteTrafficPriority.Participant(participant.vehicleId(), participant.position(),
                    participant.velocity(), List.of(participant.position(), motion.target()), participant.mode(),
                    participant.clearanceRadius(), participant.verticalClearance(), 2.0D, participant.hull());
            traffic.add(participant);
        }
        Map<UUID, RouteTrafficPriority.Decision> decisions = releaseStandoffs(
                RouteTrafficPriority.resolveFleet(traffic, settings), fleet, tick);
        for(Vehicle vehicle : fleet.values()){
            var decision = decisions.get(vehicle.participant().vehicleId());
            Vehicle other = decision == null ? null : fleet.get(decision.otherVehicleId());
            if(vehicle.lane() == null || other == null || other.lane() == null
                    || vehicle.lane().id().equals(other.lane().id())) continue;
            if(DockLaneTraffic.independent(vehicle.participant().route(), vehicle.participant().hull(),
                    other.participant().route(), other.participant().hull())){
                decisions.put(vehicle.participant().vehicleId(), RouteTrafficPriority.Decision.clear());
            }
        }
        for(Vehicle lead : laneLeaders.values()){
            var decision = decisions.get(lead.participant().vehicleId());
            Vehicle other = decision == null ? null : fleet.get(decision.otherVehicleId());
            if(decision != null && decision.yield() && other != null && other.lane() != null
                    && lead.lane().id().equals(other.lane().id()))
                decisions.put(lead.participant().vehicleId(), RouteTrafficPriority.Decision.clear());
        }
        for(Vehicle vehicle : fleet.values()) if(followers.contains(vehicle.participant().vehicleId())){
            Vehicle lead = fleet.values().stream().filter(other -> other != vehicle && other.lane() != null
                    && other.lane().id().equals(vehicle.lane().id()) && (other.lane().progress() > vehicle.lane().progress()
                    || other.lane().progress() == vehicle.lane().progress()
                    && other.participant().vehicleId().compareTo(vehicle.participant().vehicleId()) < 0))
                    .min(Comparator.comparingDouble(other -> other.lane().progress())).orElse(laneLeaders.get(vehicle.lane().id()));
            double gap = Math.max(0, lead.lane().progress() - vehicle.lane().progress()
                    - (span(lead.participant().hull()) + span(vehicle.participant().hull())) * 0.5D - 1.0D);
            var previous = decisions.get(vehicle.participant().vehicleId());
            if(previous != null && previous.yield() && previous.yieldDistance() < gap) continue;
            decisions.put(vehicle.participant().vehicleId(), new RouteTrafficPriority.Decision(true, true,
                    lead.participant().vehicleId(), RouteTrafficPriority.Encounter.SAME_DIRECTION,
                    lead.participant().position(), gap, 0, 0, gap));
        }
        Map<UUID, Directive> res = new HashMap<>();
        for(UUID id : fleet.keySet()) res.put(id, new Directive(decisions.get(id), Action.FOLLOW, null));
        for(var entry : motions.entrySet()) res.put(entry.getKey(), new Directive(decisions.get(entry.getKey()), Action.MOVE_ASIDE, entry.getValue()));

        List<Vehicle> stalled = fleet.values().stream().filter(vehicle -> stalled(vehicle, tick)
                && !followers.contains(vehicle.participant().vehicleId()))
                .sorted(Comparator.<Vehicle>comparingInt(vehicle -> decisions.get(vehicle.participant().vehicleId()).yield() ? 1 : 0)
                        .thenComparing(vehicle -> vehicle.participant().vehicleId())).toList();
        List<ProbeRequest> probes = new ArrayList<>();
        java.util.Set<UUID> assigned = new java.util.HashSet<>();
        for(Vehicle leader : stalled){
            UUID leaderId = leader.participant().vehicleId();
            if(motions.containsKey(leaderId) || leaderCooldown.getOrDefault(leaderId, Long.MIN_VALUE) > tick) continue;
            List<Vehicle> movers = new ArrayList<>(fleet.values().stream().filter(other -> !other.participant().vehicleId().equals(leaderId)
                    && other.movable() && other.lane() == null && stationary(other, tick, 20L)
                    && blocks(leader.participant(), other.participant().position(), other.participant().hull())).toList());
            boolean passing = fleet.values().stream().anyMatch(other -> !other.participant().vehicleId().equals(leaderId)
                    && other.participant().velocity().length() > 0.25D
                    && blocks(leader.participant(), other.participant().position(), other.participant().hull()));
            // Let the stalled leader move itself when nobody can clear its path, even while it yields
            boolean exhausted = !movers.isEmpty() && movers.stream().allMatch(other -> {
                Attempt attempt = attempts.get(other.participant().vehicleId());
                return attempt != null && attempt.leader.equals(leaderId) && attempt.retryTick > tick;
            });
            if(leader.movable() && leader.reroutable() && leader.lane() == null && !passing
                    && (movers.isEmpty() && !decisions.get(leaderId).yield() || exhausted)) movers.add(leader);
            for(Vehicle other : movers){
                UUID id = other.participant().vehicleId();
                if(motions.containsKey(id) || !assigned.add(id)) continue;
                boolean moving = motions.entrySet().stream().anyMatch(entry -> entry.getValue().clearingFor().equals(leaderId)
                        && fleet.get(entry.getKey()).participant().position().distanceTo(entry.getValue().target()) > 1.0D);
                if(moving) continue;
                Attempt attempt = attempts.get(id);
                if(attempt == null || !attempt.leader.equals(leaderId) || attempt.start.distanceTo(other.participant().position()) > 1.0D){
                    attempt = new Attempt(leaderId, other.participant().position());
                    attempts.put(id, attempt);
                }
                if(attempt.retryTick > tick) continue;
                if(attempt.candidates == null) attempt.candidates = List.copyOf(candidates(other.participant(), leader.participant(), attempt.start));
                List<Vec3> candidates = attempt.candidates;
                while(attempt.idx < candidates.size() && !escapeClear(other.participant(), candidates.get(attempt.idx), leaderId, fleet)) attempt.idx++;
                if(attempt.idx >= candidates.size()){
                    attempt.idx = 0;
                    attempt.candidates = null;
                    attempt.retryTick = tick + 20L;
                    continue;
                }
                probes.add(new ProbeRequest(id, leaderId, candidates.get(attempt.idx), attempt));
            }
        }
        // Round-robin pending hull work so a busy lane cannot starve another queue
        probes.sort(Comparator.comparingLong((ProbeRequest request) -> request.attempt.lastProbeTick)
                .thenComparing(ProbeRequest::id).thenComparing(ProbeRequest::leader));
        if(!probes.isEmpty()){
            ProbeRequest request = probes.getFirst();
            Attempt attempt = request.attempt;
            attempt.lastProbeTick = tick;
            Clearance clearance = probe.test(request.id, attempt.start, request.target);
            if(clearance == Clearance.CLEAR){
                Motion motion = new Motion(attempt.start, request.target, request.leader, tick);
                motions.put(request.id, motion);
                res.put(request.id, new Directive(decisions.get(request.id), Action.MOVE_ASIDE, motion));
                attempts.remove(request.id);
            }else if(clearance == Clearance.BLOCKED){
                attempt.idx++;
            }
        }
        // Keep the incoming ship still until the moving blocker has physically cleared its route
        for(var entry : motions.entrySet()){
            UUID leaderId = entry.getValue().clearingFor();
            Vehicle mover = fleet.get(entry.getKey()), leader = fleet.get(leaderId);
            if(!entry.getKey().equals(leaderId) && leader != null && mover != null
                    && blocks(leader.participant(), mover.participant().position(), mover.participant().hull()))
                res.put(leaderId, new Directive(decisions.get(leaderId), Action.WAIT, null));
        }
        directives = Map.copyOf(res);
    }

    // Reopen local planning when a retained escape becomes obstructed
    public void invalidate(UUID id, long tick){
        if(asynchronous){ invalidated.add(id); return; }
        Motion motion = motions.remove(id);
        if(motion != null){
            Attempt attempt = new Attempt(motion.clearingFor(), motion.start());
            attempt.idx = 1;
            attempt.retryTick = tick + 4L;
            attempts.put(id, attempt);
        }
    }

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        HELPERS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

    private boolean stalled(Vehicle vehicle, long tick){
        return vehicle.blocked() && stationary(vehicle, tick, 20L);
    }

    private boolean stationary(Vehicle vehicle, long tick, long duration){
        Progress val = progress.get(vehicle.participant().vehicleId());
        return val != null && tick - val.since >= duration && vehicle.participant().velocity().length() < 0.25D;
    }

    private void releasePassedMotions(Map<UUID, Vehicle> fleet, long tick){
        motions.entrySet().removeIf(entry -> {
            Motion motion = entry.getValue();
            Vehicle vehicle = fleet.get(entry.getKey()), leader = fleet.get(motion.clearingFor());
            if(vehicle == null || leader == null || tick < motion.startedTick()) return true;
            Progress val = progress.get(entry.getKey());
            if(tick - motion.startedTick() > 400L || tick - val.since > 80L
                    && vehicle.participant().position().distanceTo(motion.target()) > 1.0D){
                leaderCooldown.put(motion.clearingFor(), tick + 80L);
                return true;
            }
            if(entry.getKey().equals(motion.clearingFor())) return vehicle.participant().position().distanceTo(motion.target()) <= 0.5D;
            if(tick - motion.startedTick() < 10L) return false;
            if(!blocks(leader.participant(), motion.start(), vehicle.participant().hull())) return true;
            if(vehicle.participant().position().distanceTo(motion.target()) <= 1.0D
                    && tick - progress.get(motion.clearingFor()).since > 100L){
                leaderCooldown.put(motion.clearingFor(), tick + 80L);
                return true;
            }
            return false;
        });
    }

    private static boolean blocks(RouteTrafficPriority.Participant leader, Vec3 pos, List<AABB> hull){
        double distance = Math.max(12.0D, span(leader.hull()) * 2);
        return DockTrafficGeometry.routesConflict(DockTrafficGeometry.routePrefix(leader.route(), distance),
                leader.hull(), List.of(pos), hull);
    }

    private boolean escapeClear(RouteTrafficPriority.Participant subject, Vec3 target, UUID leaderId, Map<UUID, Vehicle> fleet){
        Vec3 start = subject.position(), delta = target.subtract(start);
        double length = delta.length();
        if(length <= 0.25D) return true;
        Vec3 direction = delta.scale(1.0D / length);
        List<AABB> bounds = subject.hull().stream().map(box -> box.move(start)).toList();
        for(Vehicle vehicle : fleet.values()){
            var other = vehicle.participant();
            if(other.vehicleId().equals(subject.vehicleId())) continue;
            for(AABB box : other.hull()){
                AABB physical = box.move(other.position()), obstacle = physical.inflate(0.5D);
                if(SubLevelParticleOcclusion.allowsOverlapDeparture(bounds, obstacle, direction, length)
                        && (SubLevelParticleOcclusion.allowsOverlapDeparture(bounds, physical, direction, length)
                        || DockTrafficGeometry.sweptIntersection(start, target, subject.hull(),
                        other.position(), other.position(), List.of(box), 0).isEmpty())) continue;
                if(DockTrafficGeometry.blocker(List.of(start, target), subject.hull(),
                        List.of(new DockTrafficGeometry.Obstacle(other.vehicleId(), List.of(obstacle)))) != null) return false;
            }
            Motion motion = motions.get(other.vehicleId());
            if(motion != null && DockTrafficGeometry.routesConflict(List.of(start, target), subject.hull(),
                    List.of(other.position(), motion.target()), other.hull())) return false;
        }
        Vehicle leader = fleet.get(leaderId);
        return leader != null && !blocks(leader.participant(), target, subject.hull());
    }

    private static List<Vec3> candidates(RouteTrafficPriority.Participant subject, RouteTrafficPriority.Participant leader, Vec3 origin){
        Vec3 forward = leader.route().stream().skip(1).map(pos -> pos.subtract(leader.position()))
                .filter(val -> val.lengthSqr() > 1.0E-8D).findFirst().orElse(new Vec3(0, 0, 1)).normalize();
        Vec3 right = new Vec3(-forward.z, 0, forward.x);
        right = right.lengthSqr() < 1.0E-8D ? new Vec3(1, 0, 0) : right.normalize();
        if(!RouteTrafficPriority.prefersUpperPass(subject.vehicleId(), leader.vehicleId())) right = right.scale(-1);
        double distance = Math.min(48.0D, Math.max(4.0D, span(subject.hull()) + span(leader.hull()) + 2));
        Vec3 up = new Vec3(0, 1, 0);
        List<Vec3> directions = subject.mode() == SablePathfinder.RouteMode.GROUND ? List.of(forward.scale(-1), forward)
                : List.of(right, up, right.scale(-1), right.add(up).normalize(), right.scale(-1).add(up).normalize(),
                forward.scale(-1), up.scale(-1), forward);
        // Try nearby clear space before requiring a full ship-length escape through distant traffic
        List<Vec3> res = new ArrayList<>();
        java.util.Set<Double> distances = new java.util.LinkedHashSet<>();
        for(double nearby : new double[]{2,4,8}) if(nearby < distance) distances.add(nearby);
        for(double scale : new double[]{1.0D,1.75D,2.5D}) distances.add(Math.min(64.0D,distance*scale));
        for(double offset : distances){
            for(Vec3 dir : directions) res.add(origin.add(dir.scale(offset)));
        }
        // Stack directly above the leader when both hulls are tall enough to block every lateral offset
        if(subject.mode() != SablePathfinder.RouteMode.GROUND){
            res.add(origin.add(up.scale(height(subject.hull()) + height(leader.hull()) + 2.0D)));
        }
        return res;
    }

    // Release a yielding vehicle when the vehicle it waits on has also stopped, so neither waits forever
    private Map<UUID, RouteTrafficPriority.Decision> releaseStandoffs(Map<UUID, RouteTrafficPriority.Decision> decisions,
            Map<UUID, Vehicle> fleet, long tick){
        Map<UUID, RouteTrafficPriority.Decision> res = new HashMap<>(decisions);
        for(var entry : decisions.entrySet()){
            UUID id = entry.getKey();
            RouteTrafficPriority.Decision decision = entry.getValue();
            if(decision == null || !decision.yield()) continue;
            Vehicle vehicle = fleet.get(id);
            Vehicle other = fleet.get(decision.otherVehicleId());
            if(!released.containsKey(id) && vehicle != null && other != null
                    && waiting(vehicle, tick) && idle(other, tick)) released.put(id, tick + standoffReleaseDuration);
            if(released.containsKey(id)) res.put(id, new RouteTrafficPriority.Decision(decision.conflict(), false,
                    decision.otherVehicleId(), decision.encounter(), decision.conflictPosition(), decision.distanceToConflict(),
                    decision.otherDistanceToConflict(), decision.routeSeparation(), decision.yieldDistance()));
        }
        return res;
    }

    // A yielding vehicle has been held in place long enough to count as a standoff
    private boolean waiting(Vehicle vehicle, long tick){
        Progress val = progress.get(vehicle.participant().vehicleId());
        return vehicle.blocked() && val != null && tick - val.since >= standoffReleaseTicks;
    }

    // The right-of-way holder is not making progress either
    private boolean idle(Vehicle vehicle, long tick){
        Progress val = progress.get(vehicle.participant().vehicleId());
        return val != null && tick - val.since >= standoffReleaseTicks
                && vehicle.participant().velocity().length() < 0.25D;
    }

    private static double height(List<AABB> hull){
        double res = 1.0D;
        for(AABB box : hull) res = Math.max(res, box.getYsize());
        return res;
    }

    private static double span(List<AABB> hull){
        double res = 1.0D;
        for(AABB box : hull) res = Math.max(res, Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize())));
        return res;
    }

    private record ProbeRequest(UUID id, UUID leader, Vec3 target, Attempt attempt){}
    private record Progress(Vec3 position, long since){}
    private static final class Attempt{
        private final UUID leader;
        private final Vec3 start;
        private int idx;
        private long retryTick = Long.MIN_VALUE;
        private long lastProbeTick = Long.MIN_VALUE;
        private List<Vec3> candidates;
        private Attempt(UUID leader, Vec3 start){ this.leader = leader; this.start = start; }
    }
}
