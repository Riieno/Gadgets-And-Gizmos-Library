package com.rieno.gadgetsandgizmos.lib.hologram;

import java.util.function.BooleanSupplier;
import java.util.function.IntBinaryOperator;

// Cache exact column heights and the maximum of each four-by-four tile in a chunk
final class TerrainColumnHeights{
    private final int[] columns = new int[256];
    private final int[] maxima = new int[16];
    private int available;

    void invalidate(int x, int z){
        if(x < 0 || z < 0) available = 0;
        else available &= ~(1 << tile(x & 15, z & 15));
    }

    double height(int fromX, int fromZ, int toX, int toZ, BooleanSupplier allowLoad, IntBinaryOperator sample){
        int height = Integer.MIN_VALUE;
        for(int baseX = fromX & ~3; baseX <= toX; baseX += 4){
            for(int baseZ = fromZ & ~3; baseZ <= toZ; baseZ += 4){
                int tile = tile(baseX, baseZ);
                if((available & (1 << tile)) == 0){
                    if(!allowLoad.getAsBoolean()) return Double.NaN;
                    int maximum = Integer.MIN_VALUE;
                    for(int x = baseX; x < baseX + 4; x++) for(int z = baseZ; z < baseZ + 4; z++){
                        int value = sample.applyAsInt(x, z);
                        columns[x * 16 + z] = value;
                        maximum = Math.max(maximum, value);
                    }
                    maxima[tile] = maximum;
                    available |= 1 << tile;
                }
                if(maxima[tile] <= height) continue;
                if(baseX >= fromX && baseZ >= fromZ && baseX + 3 <= toX && baseZ + 3 <= toZ){
                    height = maxima[tile];
                    continue;
                }
                for(int x = Math.max(fromX, baseX); x <= Math.min(toX, baseX + 3); x++){
                    for(int z = Math.max(fromZ, baseZ); z <= Math.min(toZ, baseZ + 3); z++){
                        height = Math.max(height, columns[x * 16 + z]);
                    }
                }
            }
        }
        return height + 1.0D;
    }

    private static int tile(int x, int z){ return (x >> 2) * 4 + (z >> 2); }
}
