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
        var diagonal = MovingChunkResidency.desiredChunks(List.of(new MovingChunkResidency.Region(bounds, new Vec3(32, 0, 32))));
        require(diagonal.contains(new ChunkPos(0, 0)) && diagonal.contains(new ChunkPos(4, 4)),
                "The swept corridor omitted the current or leading footprint");
        require(!diagonal.contains(new ChunkPos(5, -1)) && !diagonal.contains(new ChunkPos(-1, 5)),
                "A diagonal sweep requested the unused corners of its rectangle");
        var reverse = MovingChunkResidency.desiredChunks(List.of(new MovingChunkResidency.Region(bounds, new Vec3(-32, 0, -32))));
        require(reverse.contains(new ChunkPos(-4, -4)) && !reverse.contains(new ChunkPos(1, -5)),
                "The sweep failed to prioritize the corridor at negative coordinates");
        var stationary = MovingChunkResidency.desiredChunks(List.of(new MovingChunkResidency.Region(bounds, Vec3.ZERO)));
        require(stationary.isEmpty(), "Stationary ships should not request predicted terrain");

        var budget = new MovingChunkResidency.LoadBudget();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        for(int tick = 0; tick < 4; tick++){
            budget.begin(tick, pos -> false);
            for(int idx = 0; idx < 3; idx++){
                require(budget.start(new ChunkPos(3 * tick + idx, 0), idx == 0 ? a : b), "A shared load slot was rejected");
            }
            budget.begin(tick, pos -> true);
            require(!budget.start(new ChunkPos(100, 0), b), "Another lease reset the limit in the same tick");
        }
        budget.begin(4, pos -> false);
        require(!budget.start(new ChunkPos(100, 0), b), "Pending generation exceeded its cross-tick limit");
        budget.begin(5, pos -> pos.x == 0);
        require(budget.start(new ChunkPos(100, 0), b), "A loaded chunk failed to free a slot");
        require(!budget.start(new ChunkPos(100, 0), a), "Overlapping ships duplicated an in-flight request");
        budget.closed(b);
        budget.begin(6, pos -> false);
        require(budget.start(new ChunkPos(100, 0), a), "A removed lease left an in-flight request behind");
        System.out.println("PASS: Moving ships request only their swept corridor and share a bounded chunk load queue.");
    }

    private static void require(boolean pass, String message){ if(!pass) throw new AssertionError(message); }
}
