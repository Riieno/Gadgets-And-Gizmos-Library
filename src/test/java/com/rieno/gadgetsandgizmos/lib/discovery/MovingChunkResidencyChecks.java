package com.rieno.gadgetsandgizmos.lib.discovery;

import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;

public final class MovingChunkResidencyChecks{
    private MovingChunkResidencyChecks(){}

    public static void run(){
        AABB bounds = new AABB(1, 64, 1, 9, 73, 9);
        var diagonal = corridor(bounds, new Vec3(32, 0, 32));
        require(diagonal.contains(new ChunkPos(0, 0)) && diagonal.contains(new ChunkPos(4, 4)),
                "The swept corridor omitted the current or leading footprint");
        require(!diagonal.contains(new ChunkPos(5, -1)) && !diagonal.contains(new ChunkPos(-1, 5)),
                "A diagonal sweep requested the unused corners of its rectangle");
        var reverse = corridor(bounds, new Vec3(-32, 0, -32));
        require(reverse.contains(new ChunkPos(-4, -4)) && !reverse.contains(new ChunkPos(1, -5)),
                "The sweep failed to prioritize the corridor at negative coordinates");
        var stationary = corridor(bounds, Vec3.ZERO);
        require(stationary.isEmpty(), "Stationary ships should not request predicted terrain");

        checkMotion(bounds);
        checkLoadPressure();

        var budget = new MovingChunkResidency.LoadBudget();
        UUID first = UUID.randomUUID(), second = UUID.randomUUID();
        for(int tick = 0; tick < 4; tick++){
            budget.begin(tick, 30.0D, pos -> false);
            for(int idx = 0; idx < 3; idx++){
                require(budget.start(new ChunkPos(3 * tick + idx, 0), idx == 0 ? first : second, true), "A shared load slot was rejected");
            }
            budget.begin(tick, 30.0D, pos -> true);
            require(!budget.start(new ChunkPos(100, 0), second, true), "Another lease reset the limit in the same tick");
        }
        budget.begin(4, 30.0D, pos -> false);
        require(!budget.start(new ChunkPos(100, 0), second, true), "Pending generation exceeded its cross-tick limit");
        budget.begin(5, 30.0D, pos -> pos.x == 0);
        require(budget.start(new ChunkPos(100, 0), second, true), "A loaded chunk failed to free a slot");
        require(!budget.start(new ChunkPos(100, 0), first, true), "Overlapping ships duplicated an in-flight request");
        budget.closed(second);
        budget.begin(6, 30.0D, pos -> false);
        require(budget.start(new ChunkPos(100, 0), first, true), "A removed lease left an in-flight request behind");
        System.out.println("PASS: Moving ships request only their swept corridor and share a bounded chunk load queue.");
    }

    private static MovingChunkResidency.TrackedRegion track(UUID id, AABB bounds, Vec3 velocity, boolean priority){
        return new MovingChunkResidency.TrackedRegion(id, new MovingChunkResidency.Region(bounds, velocity), priority);
    }

    private static List<ChunkPos> corridor(AABB bounds, Vec3 velocity){
        var predictor = new MovingChunkPrediction();
        return predictor.predict(List.of(track(null, bounds, velocity, false)), 0L, 2.0D).stream()
                .map(MovingChunkPrediction.Target::pos).toList();
    }

    private static void checkMotion(AABB bounds){
        var predictor = new MovingChunkPrediction();
        UUID body = UUID.randomUUID();
        var diagonal = predictor.predict(List.of(track(body, bounds, new Vec3(120, 0, 120), false)), 0, 3.0D);
        require(diagonal.stream().anyMatch(target -> target.pos().equals(new ChunkPos(22, 22)))
                && diagonal.stream().noneMatch(target -> Math.abs(target.pos().x - target.pos().z) > 1),
                "Long diagonal corridors must not vanish or include unswept terrain");
        var reversed = predictor.predict(List.of(track(body, bounds, new Vec3(-200, 0, 0), false)), 3, 3.0D);
        require(reversed.stream().noneMatch(target -> target.pos().x > 0)
                && reversed.stream().anyMatch(target -> target.pos().x == -38),
                "A reversal retained the previous route or lost the 600-block lead");
        var turned = predictor.predict(List.of(track(body, bounds, new Vec3(-205, 0, 9), false)), 6, 3.0D);
        require(turned.stream().anyMatch(target -> target.pos().z >= 5 && target.pos().x < -38),
                "A turn with rising speed did not bend and extend the forecast");
        var priority = predictor.predict(List.of(track(body, bounds, new Vec3(80, 0, 0), false),
                track(UUID.randomUUID(), bounds.move(0, 0, 32), new Vec3(80, 0, 0), true)), 9, 3.0D);
        require(priority.getFirst().priority() && priority.getFirst().imminent(),
                "A passenger lost priority to a hull at the same arrival time");
        require(priority.stream().dropWhile(MovingChunkPrediction.Target::imminent)
                .noneMatch(MovingChunkPrediction.Target::imminent), "A speculative chunk preceded imminent terrain");
        require(corridor(bounds, new Vec3(Double.NaN, 0, 1)).isEmpty()
                && corridor(bounds.inflate(1000000), new Vec3(32, 0, 0)).isEmpty(),
                "Invalid or unbounded geometry triggered a terrain sweep");
        require(corridor(bounds.inflate(52), new Vec3(400, 0, 0)).size() == MovingChunkPrediction.MAX_CHUNKS,
                "The corridor did not preserve its bounded leading footprint");
    }

    private static void checkLoadPressure(){
        var budget = new MovingChunkResidency.LoadBudget();
        UUID owner = UUID.randomUUID();
        ChunkPos pos = new ChunkPos(5, 5);
        budget.begin(0, 20, ignored -> false);
        double initial = budget.lookaheadSeconds();
        require(budget.start(pos, owner, false), "Healthy servers should schedule speculative terrain");
        budget.begin(60, 20, ignored -> true);
        double slow = budget.lookaheadSeconds();
        require(slow > initial && budget.start(pos, owner, false), "Slower loads did not extend the lead");
        budget.begin(61, 20, ignored -> true);
        require(budget.lookaheadSeconds() < slow, "Faster loads did not shorten the lead");
        double healthy = budget.lookaheadSeconds();
        budget.begin(62, 30, ignored -> false);
        require(budget.lookaheadSeconds() < healthy, "Normal load retained spare-time lookahead");
        budget.begin(63, 45, ignored -> false);
        require(budget.lookaheadSeconds() <= 1.5D && budget.start(pos, owner, false)
                && !budget.start(new ChunkPos(6, 5), owner, false), "Tick pressure did not throttle speculation");
        budget.begin(64, 50, ignored -> false);
        require(budget.lookaheadSeconds() == 1.5D && budget.start(new ChunkPos(6, 5), owner, false)
                && !budget.start(new ChunkPos(7, 5), owner, false), "The forecast collapsed at 50 MSPT");
        budget.begin(65, 200, ignored -> false);
        require(budget.lookaheadSeconds() == 1.5D && budget.start(new ChunkPos(7, 5), owner, true)
                && !budget.canInspect(false), "Speculation competed with imminent terrain under overload");
        budget.begin(66, 200, ignored -> false);
        require(budget.start(new ChunkPos(8, 5), owner, false), "Spare capacity could not prepare the next chunk");
        budget.begin(67, 200, ignored -> false);
        require(!budget.canInspect(false) && budget.start(new ChunkPos(9, 5), owner, true),
                "Four outstanding loads must reserve the remaining capacity for imminent terrain");
        budget.begin(150, 20, ignored -> false);
        require(!budget.pending(pos) && budget.canInspect(false), "Expired loads did not restore capacity");
        for(int idx = 0; idx < 10; idx++){
            budget.begin(150 + idx / 3, 20, ignored -> false);
            require(budget.start(new ChunkPos(idx, 0), owner, false), "A spare speculative slot was lost");
        }
        UUID passenger = UUID.randomUUID();
        require(!budget.start(pos, owner, false) && budget.start(pos, passenger, true)
                && budget.start(new ChunkPos(6, 5), passenger, true),
                "Speculative work starved the next ship's imminent chunks");
        budget.begin(154, 20, ignored -> false);
        require(!budget.start(new ChunkPos(7, 5), passenger, true),
                "Urgent requests bypassed the shared in-flight limit");
        System.out.println("PASS: Terrain load latency, MSPT throttling and urgent slots respect the shared budget.");
    }

    private static void require(boolean pass, String message){ if(!pass) throw new AssertionError(message); }
}
