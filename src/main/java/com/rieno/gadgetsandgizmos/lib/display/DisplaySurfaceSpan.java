package com.rieno.gadgetsandgizmos.lib.display;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.List;
import java.util.function.Predicate;
import java.util.stream.IntStream;

// Resolve one horizontal display row in screen coordinates without loading neighbouring chunks
public record DisplaySurfaceSpan(BlockPos origin, Direction right, int width){
    public DisplaySurfaceSpan{
        origin = origin.immutable();
        if(right.getAxis().isVertical() || width < 1) throw new IllegalArgumentException("A horizontal display span needs a positive width");
    }

    public static DisplaySurfaceSpan discover(BlockPos seed, Direction right, Predicate<BlockPos> matches, int limit){
        if(limit < 1) throw new IllegalArgumentException("A positive width limit is required");
        BlockPos origin = seed.immutable();
        // Anchor bounded canvases at the same loaded row edge, even when the row exceeds one canvas
        int distance = 0;
        for(int index = 1; index < 4096 && matches.test(origin.relative(right.getOpposite())); index++){
            origin = origin.relative(right.getOpposite());
            distance++;
        }
        origin = origin.relative(right, distance / limit * limit);
        int width = 1;
        while(width < limit && matches.test(origin.relative(right, width))) width++;
        return new DisplaySurfaceSpan(origin, right, width);
    }

    public List<BlockPos> members(){
        return IntStream.range(0, width).mapToObj(index -> origin.relative(right, index)).toList();
    }
}
