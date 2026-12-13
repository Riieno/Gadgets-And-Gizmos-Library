package com.rieno.gadgetsandgizmos.lib.discovery;

import com.rieno.gadgetsandgizmos.lib.blockentity.EmbeddedBlockEntities;
import com.rieno.gadgetsandgizmos.lib.control.ControlDisplay;
import com.rieno.gadgetsandgizmos.lib.control.ControllerLinkers;
import com.rieno.gadgetsandgizmos.lib.control.DimensionalControlAccess;
import com.rieno.gadgetsandgizmos.lib.control.FaceBoundSignalRoute;
import com.rieno.gadgetsandgizmos.lib.display.AccDisplaySourceRegistry;
import com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

// Describe a linked support on its owning server without requiring that world on a viewer's client
public record ControllerTargetDescription(String targetId, ControllerDiscoveryNode block, boolean displaySource){
    public static @Nullable ControllerTargetDescription describe(BlockEntity owner, ControllerDiscoveryNode reference, @Nullable Direction face){
        if(owner == null || reference == null || reference.blockPos() == null) return null;
        var level = DimensionalControlAccess.resolve(owner, reference.dimension());
        if(level == null || level.isClientSide) return null;
        var pos = reference.blockPos();
        if(ControllerLinkers.isPlane(reference.blockId())){
            if(face == null) return null;
            pos = new FaceBoundSignalRoute(pos, face).resolveSupport(p -> WorldSpaces.loadedBlockState(level, reference.subLevelId(), p));
            if(pos == null) return null;
        }
        var state = WorldSpaces.loadedBlockState(level, reference.subLevelId(), pos);
        if(state == null || state.isAir()) return null;
        var physical = WorldSpaces.loadedBlockEntity(level, reference.subLevelId(), pos);
        boolean source = false;
        for(var component : EmbeddedBlockEntities.components(physical)){
            source |= AccDisplaySourceRegistry.isSource(component);
            if(component instanceof ControlDisplay) state = component.getBlockState();
        }
        var resolved = reference.withBlockTarget(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(),
                state.getBlock().getName().getString(), pos).withDimension(level.dimension().location().toString());
        return new ControllerTargetDescription(reference.nodeId(), resolved, source);
    }
    // Keep the original face proxy identity and position when presenting its supported block
    public ControllerDiscoveryNode presentation(ControllerDiscoveryNode reference){
        return reference.withBlockTarget(block.blockId(), block.label(), reference.blockPos()).withDimension(block.dimension());
    }
    public CompoundTag toTag(){
        var tag = new CompoundTag(); tag.putString("Target", targetId); tag.put("Block", block.toTag()); tag.putBoolean("DisplaySource", displaySource);
        return tag;
    }
    public static @Nullable ControllerTargetDescription fromTag(CompoundTag tag){
        var block = ControllerDiscoveryNode.fromTag(tag.getCompound("Block"));
        return block == null || tag.getString("Target").isBlank() ? null
                : new ControllerTargetDescription(tag.getString("Target"), block, tag.getBoolean("DisplaySource"));
    }
}
