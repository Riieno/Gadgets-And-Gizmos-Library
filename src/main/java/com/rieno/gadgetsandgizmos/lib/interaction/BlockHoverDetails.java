package com.rieno.gadgetsandgizmos.lib.interaction;

import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import java.util.List;

// Supply equipment-independent look-at information and an optional selection outline
public interface BlockHoverDetails{
    @Nullable Details hoverDetails(Vec3 localHit);
    // Hide the free-standing overlay while equipment, such as goggles, shows these details in its own tooltip
    default boolean hoverDetailsInEquipment(net.minecraft.world.entity.player.Player player){ return false; }
    record Details(List<Component> lines, VoxelShape outline, int color){
        public Details{
            lines = List.copyOf(lines);
            java.util.Objects.requireNonNull(outline);
        }
    }
}
