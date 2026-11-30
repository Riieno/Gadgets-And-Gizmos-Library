package com.rieno.gadgetsandgizmos.lib.blockentity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.function.Function;

// Check a virtual shape against only the block cells it actually occupies, without loading neighbours
public final class BlockShapeClearance{
    private BlockShapeClearance(){}

    // Shapes use their own block coordinates; null means that the requested cell is unavailable
    public static boolean clear(BlockPos origin, VoxelShape region, Function<BlockPos, VoxelShape> shapes){
        if(region.isEmpty()) return true;
        var bounds = region.bounds();
        for(var offset : BlockPos.betweenClosed((int)Math.floor(bounds.minX), (int)Math.floor(bounds.minY), (int)Math.floor(bounds.minZ),
                (int)Math.ceil(bounds.maxX) - 1, (int)Math.ceil(bounds.maxY) - 1, (int)Math.ceil(bounds.maxZ) - 1)){
            var obstacle = shapes.apply(origin.offset(offset));
            if(obstacle == null || Shapes.joinIsNotEmpty(region, obstacle.move(offset.getX(), offset.getY(), offset.getZ()), BooleanOp.AND)) return false;
        }
        return true;
    }
}
