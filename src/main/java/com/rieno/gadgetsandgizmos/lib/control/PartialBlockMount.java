package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

// Share exact pixel offsets and replacement contexts for components mounted on partial blocks
public final class PartialBlockMount{
    private PartialBlockMount(){}

    public static int surfaceOffsetPixels(Vec3 localHit, Direction face){
        double distance = switch(face){
            case EAST -> localHit.x;
            case WEST -> 1 - localHit.x;
            case UP -> localHit.y;
            case DOWN -> 1 - localHit.y;
            case SOUTH -> localHit.z;
            case NORTH -> 1 - localHit.z;
        };
        return net.minecraft.util.Mth.clamp((int)Math.round(distance * 16), 0, 16);
    }

    // Slab mounts stay horizontal and use the exposed top of any non-full collision shape
    public static int topOffset(UseOnContext ctx){
        if(ctx.getClickedFace() != Direction.UP) return 0;
        BlockPos pos = ctx.getClickedPos();
        BlockState state = ctx.getLevel().getBlockState(pos);
        var shape = state.getShape(ctx.getLevel(), pos);
        if(state.isAir() || shape.isEmpty() || net.minecraft.world.level.block.Block.isShapeFullBlock(shape)) return 0;
        return surfaceOffsetPixels(ctx.getClickLocation().subtract(pos.getX(), pos.getY(), pos.getZ()), Direction.UP);
    }

    public static class PlacementContext extends BlockPlaceContext{
        private final int offset;
        public PlacementContext(UseOnContext ctx, int offset){
            super(ctx);
            this.offset = offset;
            replaceClicked = true;
        }
        public int offset(){ return offset; }
    }
}
