package com.rieno.gadgetsandgizmos.lib.hologram;

import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntBinaryOperator;

public final class TerrainColumnHeightChecks{
    private TerrainColumnHeightChecks(){}

    public static void run(){
        var heights = new TerrainColumnHeights();
        var calls = new AtomicInteger();
        int[][] world = new int[16][16];
        IntBinaryOperator sample = (x, z) -> { calls.incrementAndGet(); return world[x][z]; };
        var random = new Random(720);
        for(int x = 0; x < 16; x++) for(int z = 0; z < 16; z++) world[x][z] = random.nextInt(-64, 320);
        require(Double.isNaN(heights.height(0, 0, 3, 3, () -> false, sample)), "Unobserved terrain must stay unknown");
        require(calls.get() == 0, "An exhausted budget read terrain");
        for(int idx = 0; idx < 1000; idx++){
            int minX = random.nextInt(16), minZ = random.nextInt(16);
            int maxX = random.nextInt(minX, 16), maxZ = random.nextInt(minZ, 16);
            int max = Integer.MIN_VALUE;
            for(int x = minX; x <= maxX; x++) for(int z = minZ; z <= maxZ; z++) max = Math.max(max, world[x][z]);
            require(heights.height(minX, minZ, maxX, maxZ, () -> true, sample) == max + 1,
                    "Tiles must match exact rectangle maxima, including partial edges");
        }
        require(calls.get() == 256, "Overlapping footprints must reuse previously sampled columns");
        world[3][3] = 320;
        heights.invalidate(3, 3);
        require(Double.isNaN(heights.height(0, 0, 3, 3, () -> false, sample)), "An edited tile must not reuse a stale maximum");
        require(heights.height(0, 0, 3, 3, () -> true, sample) == 321, "A new blocker must raise the sampled floor");
        require(calls.get() == 272, "Only the edited tile should be sampled again");
        heights.invalidate(-1, -1);
        require(Double.isNaN(heights.height(15, 15, 15, 15, () -> false, sample)), "Section replacement must invalidate all tiles");
        System.out.println("PASS: Flight terrain tiles match exact heights, reuse overlapping reads, and invalidate promptly.");
    }

    private static void require(boolean pass, String message){ if(!pass) throw new AssertionError(message); }
}
