package com.rieno.gadgetsandgizmos.lib.blockentity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

// Read nested backing geometry without constructing block entities or invoking their lifecycle
public final class EmbeddedBlockShapes{
    private static final ThreadLocal<Context> CONTEXT = new ThreadLocal<>();
    private EmbeddedBlockShapes(){}

    public interface Container{
        Vec3 embeddedShapeOffset(BlockState state);
    }

    public record Snapshot(BlockState state, Vec3 offset, @Nullable Snapshot backing){}

    public static @Nullable Snapshot snapshot(@Nullable BlockState state, @Nullable CompoundTag data, Vec3 offset){
        return snapshot(state, data, offset, 0);
    }

    private static @Nullable Snapshot snapshot(@Nullable BlockState state, @Nullable CompoundTag data, Vec3 offset, int depth){
        if(state == null || state.isAir() || depth >= 32) return null;
        Snapshot backing = null;
        if(data != null && data.contains("MountedBacking")){
            var child = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), data.getCompound("MountedBacking"));
            Vec3 childOffset = state.getBlock() instanceof Container container ? container.embeddedShapeOffset(state) : Vec3.ZERO;
            backing = snapshot(child, data.getCompound("MountedBackingEntity"), childOffset, depth + 1);
        }
        return new Snapshot(state, offset, backing);
    }

    public static VoxelShape shape(Snapshot snapshot, BlockGetter level, BlockPos pos, CollisionContext context){
        Context previous = CONTEXT.get();
        CONTEXT.set(new Context(level, pos.immutable(), snapshot));
        try{
            var offset = snapshot.offset();
            return snapshot.state().getShape(level, pos, context).move(offset.x, offset.y, offset.z);
        }finally{
            if(previous == null) CONTEXT.remove();
            else CONTEXT.set(previous);
        }
    }

    // A shape scoped by an outer host takes precedence over the physical block entity at this position
    public static @Nullable VoxelShape backingShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context){
        Context current = CONTEXT.get();
        Snapshot backing;
        if(current != null && current.level() == level && current.pos().equals(pos) && current.snapshot().state() == state){
            backing = current.snapshot().backing();
        }else{
            var entity = level.getBlockEntity(pos);
            backing = entity instanceof EmbeddedBlockEntityProvider provider ? provider.getEmbeddedBlockShapeSnapshot() : null;
        }
        return backing == null ? null : shape(backing, level, pos, context);
    }

    private record Context(BlockGetter level, BlockPos pos, Snapshot snapshot){}
}
