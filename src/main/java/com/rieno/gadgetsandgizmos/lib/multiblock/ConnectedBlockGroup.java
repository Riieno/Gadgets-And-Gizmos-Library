package com.rieno.gadgetsandgizmos.lib.multiblock;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.function.Predicate;

// Discover face-connected blocks without loading chunks or retaining stale topology
public record ConnectedBlockGroup(List<BlockPos> members, BlockPos min, BlockPos max, boolean complete){
    public ConnectedBlockGroup{
        members = members.stream().map(BlockPos::immutable).toList();
        min = min.immutable();
        max = max.immutable();
    }

    // Bound traversal and report unavailable neighbours separately from confirmed members
    public static ConnectedBlockGroup discover(BlockPos seed, Predicate<BlockPos> available,
            Predicate<BlockPos> matches, int limit){
        if(limit < 1) throw new IllegalArgumentException("A positive member limit is required");
        var pending = new ArrayDeque<BlockPos>();
        var visited = new HashSet<BlockPos>();
        var members = new java.util.ArrayList<BlockPos>();
        pending.add(seed.immutable());
        boolean complete = true;
        while(!pending.isEmpty()){
            BlockPos pos = pending.removeFirst();
            if(!visited.add(pos)) continue;
            if(!available.test(pos)){ complete = false; continue; }
            if(!matches.test(pos)) continue;
            if(members.size() == limit){ complete = false; break; }
            members.add(pos);
            for(Direction dir : Direction.values()) pending.addLast(pos.relative(dir));
        }
        members.sort(Comparator.<BlockPos>comparingInt(BlockPos::getX).thenComparingInt(BlockPos::getY)
                .thenComparingInt(BlockPos::getZ));
        BlockPos min = seed, max = seed;
        if(!members.isEmpty()){
            min = members.getFirst();
            max = min;
            for(BlockPos pos : members){
                min = new BlockPos(Math.min(min.getX(), pos.getX()), Math.min(min.getY(), pos.getY()), Math.min(min.getZ(), pos.getZ()));
                max = new BlockPos(Math.max(max.getX(), pos.getX()), Math.max(max.getY(), pos.getY()), Math.max(max.getZ(), pos.getZ()));
            }
        }
        return new ConnectedBlockGroup(members, min, max, complete);
    }

    public int size(){ return members.size(); }
    public BlockPos origin(){ return members.isEmpty() ? min : members.getFirst(); }
    public int sizeX(){ return members.isEmpty() ? 0 : max.getX() - min.getX() + 1; }
    public int sizeY(){ return members.isEmpty() ? 0 : max.getY() - min.getY() + 1; }
    public int sizeZ(){ return members.isEmpty() ? 0 : max.getZ() - min.getZ() + 1; }
}
