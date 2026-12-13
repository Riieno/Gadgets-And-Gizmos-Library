package com.rieno.gadgetsandgizmos.lib.view;

import com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

// Identify a loaded view source in a dimension and optional SubLevel
public record ViewReference(ResourceLocation dimension, @Nullable UUID subLevelId, BlockPos blockPos,
                            @Nullable UUID entityId){
    public ViewReference(ResourceLocation dimension, @Nullable UUID subLevelId, BlockPos blockPos){
        this(dimension, subLevelId, blockPos, null);
    }

    public static ViewReference of(net.minecraft.world.entity.Entity entity){
        return new ViewReference(entity.level().dimension().location(), null, BlockPos.ZERO, entity.getUUID());
    }

    // Retain an immutable source position
    public ViewReference{ blockPos = blockPos.immutable(); }

    // Compare dimension ownership without resolving or requesting any terrain.
    public boolean isInDimension(@Nullable Level level){
        return level != null && dimension.equals(level.dimension().location());
    }

    // Resolve only a loaded source in the requested dimension
    public @Nullable ViewSource resolve(Level level){
        if(!isInDimension(level)) return null;
        if(entityId != null){
            var root = level.isClientSide ? null : WorldSpaces.root(level);
            net.minecraft.world.entity.Entity entity = level.isClientSide
                    ? level.players().stream().filter(player -> entityId.equals(player.getUUID())).findFirst().orElse(null)
                    : root == null ? null : root.getEntity(entityId);
            return entity != null && entity.isAlive() ? new EntityViewSource(entity) : null;
        }
        if(!WorldSpaces.isTargetLoaded(level, subLevelId, blockPos)) return null;
        Level target = WorldSpaces.targetLevel(level, subLevelId);
        if(target == null) return null;
        BlockEntity be = target.getBlockEntity(blockPos);
        return be instanceof ViewSource src && src.isViewAvailable() ? src : null;
    }

    // Capture the current source ownership
    public static ViewReference of(BlockEntity be){
        return new ViewReference(be.getLevel().dimension().location(),
                WorldSpaces.containingId(be), be.getBlockPos());
    }

    // Save a source reference for packets and display frames
    public CompoundTag toTag(){
        CompoundTag tag = new CompoundTag();
        tag.putString("Dimension", dimension.toString());
        tag.putLong("BlockPos", blockPos.asLong());
        if(entityId != null) tag.putUUID("Entity", entityId);
        if(subLevelId != null) tag.putUUID("SubLevel", subLevelId);
        return tag;
    }

    // Read a source reference without inventing a default target
    public static @Nullable ViewReference fromTag(CompoundTag tag){
        ResourceLocation dim = ResourceLocation.tryParse(tag.getString("Dimension"));
        if(dim == null || !tag.contains("BlockPos")) return null;
        return new ViewReference(dim, tag.hasUUID("SubLevel") ? tag.getUUID("SubLevel") : null,
                BlockPos.of(tag.getLong("BlockPos")), tag.hasUUID("Entity") ? tag.getUUID("Entity") : null);
    }
}
