package com.rieno.gadgetsandgizmos.lib.interaction;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

// Share slot hit regions with their rotated block outlines
public record SlotInteractionLayout(List<AABB> slots){
    public SlotInteractionLayout{ slots = List.copyOf(slots); }

    public int slotAt(Vec3 hit, Direction facing, double heightOffset){
        Vec3 local = toNorth(hit.add(0, -heightOffset, 0), facing);
        for(int idx = 0; idx < slots.size(); idx++){
            if(slots.get(idx).inflate(0.0001).contains(local)) return idx;
        }
        return -1;
    }

    public VoxelShape shape(int slot, Direction facing, double heightOffset){
        return rotate(Shapes.create(slots.get(slot)), facing).move(0, heightOffset, 0);
    }

    // Reuse each installed-slot mask while preserving the original union order
    public java.util.function.IntFunction<VoxelShape> combinations(VoxelShape base, Direction facing, double heightOffset){
        VoxelShape[] parts = new VoxelShape[slots.size()];
        for(int idx = 0; idx < parts.length; idx++) parts[idx] = shape(idx, facing, heightOffset);
        return com.rieno.gadgetsandgizmos.lib.geometry.VoxelShapeCache.combinations(base, parts);
    }

    public static VoxelShape rotate(VoxelShape shape, Direction facing){
        VoxelShape res = shape;
        int turns = turns(facing);
        for(int idx = 0; idx < turns; idx++){
            VoxelShape rotated = Shapes.empty();
            for(AABB box : res.toAabbs()) rotated = Shapes.or(rotated,
                    Shapes.box(1 - box.maxZ, box.minY, box.minX, 1 - box.minZ, box.maxY, box.maxX));
            res = rotated;
        }
        return res;
    }

    public static Vec3 toNorth(Vec3 point, Direction facing){
        Vec3 res = point;
        for(int idx = 0; idx < turns(facing); idx++) res = new Vec3(res.z, res.y, 1 - res.x);
        return res;
    }

    private static int turns(Direction facing){
        return switch(facing){ case EAST -> 1; case SOUTH -> 2; case WEST -> 3; default -> 0; };
    }
}
