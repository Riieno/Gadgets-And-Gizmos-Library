package com.rieno.gadgetsandgizmos.lib.tablet;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;
import java.util.Objects;
import java.util.UUID;

// Describe a selected block without depending on a tablet host implementation
public record TabletBinding(String type, @Nullable UUID subLevelId, BlockPos pos, String label, String dimension){
    public TabletBinding(String type, @Nullable UUID subLevelId, BlockPos pos, String label){
        this(type, subLevelId, pos, label, com.rieno.gadgetsandgizmos.lib.control.DimensionBindingScope.current());
    }
    public TabletBinding{
        type = type == null ? "" : type.trim();
        pos = Objects.requireNonNull(pos, "pos").immutable();
        label = label == null ? "" : label.trim();
        dimension = dimension == null ? "" : dimension.trim();
    }
    public boolean sameTarget(TabletBinding other){
        return other != null && dimension.equals(other.dimension) && Objects.equals(subLevelId, other.subLevelId) && pos.equals(other.pos);
    }
    public String key(){ return (dimension.isBlank() ? "" : dimension + "|") + (subLevelId == null ? "world" : subLevelId.toString()) + ":" + pos.asLong(); }
    public TabletBinding withDimension(String value){ return new TabletBinding(type, subLevelId, pos, label, value); }

    // Older bindings resolve only when one loaded destination matches; coordinates alone cannot select between dimensions
    public net.minecraft.world.level.block.entity.BlockEntity resolveLoaded(net.minecraft.world.level.Level origin,
            java.util.function.Predicate<net.minecraft.world.level.block.entity.BlockEntity> matches){
        if(origin == null) return null;
        if(!dimension.isBlank() || origin.getServer() == null){
            var level = com.rieno.gadgetsandgizmos.lib.control.DimensionalControlAccess.loadedDimension(origin, dimension);
            var target = com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces.find(level, subLevelId, pos, true);
            return target != null && matches.test(target) ? target : null;
        }
        net.minecraft.world.level.block.entity.BlockEntity found = null;
        for(var level : origin.getServer().getAllLevels()){
            var target = com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces.find(level, subLevelId, pos, true);
            if(target == null || !matches.test(target)) continue;
            if(found != null && found != target) return null;
            found = target;
        }
        return found;
    }

    public CompoundTag toTag(){
        var tag = new CompoundTag();
        tag.putString("Type", type); tag.putLong("Pos", pos.asLong()); tag.putString("Label", label);
        if(subLevelId != null) tag.putUUID("SubLevel", subLevelId);
        if(!dimension.isBlank()) tag.putString("Dimension", dimension);
        return tag;
    }
    public static @Nullable TabletBinding fromTag(CompoundTag tag){
        return tag == null || !tag.contains("Pos") ? null : new TabletBinding(tag.getString("Type"),
                tag.hasUUID("SubLevel") ? tag.getUUID("SubLevel") : null, BlockPos.of(tag.getLong("Pos")), tag.getString("Label"), tag.getString("Dimension"));
    }
}
