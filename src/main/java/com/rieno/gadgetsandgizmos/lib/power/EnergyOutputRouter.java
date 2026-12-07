package com.rieno.gadgetsandgizmos.lib.power;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.energy.IEnergyStorage;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

// Coordinate one multiblock's external outputs without rediscovering all its neighbours every tick
public final class EnergyOutputRouter{
    private Level level;
    private List<? extends BlockEntity> members;
    private BlockPos origin;
    private final List<Group> groups = new ArrayList<>();
    private final List<IEnergyStorage> seen = new ArrayList<>(6);
    private long tick = Long.MIN_VALUE;

    public void invalidate(){ level = null; members = null; groups.clear(); tick = Long.MIN_VALUE; }

    // Call on the owning server thread with immutable, replace-on-change multiblock membership
    public long tick(Level current, List<? extends BlockEntity> currentMembers, IEnergyStorage source){
        if(current == null || current.isClientSide || source == null) return 0;
        BlockPos first = currentMembers.isEmpty() ? null : currentMembers.getFirst().getBlockPos();
        if(level != current || members != currentMembers || !java.util.Objects.equals(origin, first)) rebuild(current, currentMembers);
        long time = current.getGameTime();
        if(tick == time) return 0;
        tick = time;
        if(!source.canExtract() || source.extractEnergy(Integer.MAX_VALUE, true) <= 0) return 0;
        long moved = 0;
        for(Group group : groups){
            if(group.owner().isRemoved() || group.owner().getLevel() != current
                    || !group.owner().getBlockPos().equals(group.pos())) continue;
            seen.clear();
            for(EnergyEndpoint port : group.ports()){
                IEnergyStorage target = port.storage();
                if(target == null || target == source || !target.canReceive() || target.canExtract()) continue;
                boolean duplicate = false;
                for(IEnergyStorage prev : seen) if(prev == target){ duplicate = true; break; }
                if(duplicate) continue;
                seen.add(target);
                moved += EnergyTransfer.transfer(source, target);
            }
        }
        return moved;
    }

    private void rebuild(Level current, List<? extends BlockEntity> currentMembers){
        invalidate();
        level = current;
        members = currentMembers;
        origin = currentMembers.isEmpty() ? null : currentMembers.getFirst().getBlockPos().immutable();
        Set<BlockPos> internal = new HashSet<>();
        for(BlockEntity member : currentMembers) internal.add(member.getBlockPos().immutable());
        for(BlockEntity member : currentMembers){
            List<EnergyEndpoint> ports = new ArrayList<>();
            for(Direction face : Direction.values()){
                BlockPos target = member.getBlockPos().relative(face);
                if(!internal.contains(target)) ports.add(new EnergyEndpoint(current, target, face.getOpposite()));
            }
            if(!ports.isEmpty()) groups.add(new Group(member, member.getBlockPos().immutable(), List.copyOf(ports)));
        }
    }

    private record Group(BlockEntity owner, BlockPos pos, List<EnergyEndpoint> ports){}
}
