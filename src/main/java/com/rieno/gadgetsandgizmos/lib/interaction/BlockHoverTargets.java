package com.rieno.gadgetsandgizmos.lib.interaction;

import com.rieno.gadgetsandgizmos.lib.tooltip.TooltipComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.function.Function;

// Share the client's hovered position so equipment tooltips, such as goggles, can show the same details as the hover overlay
public final class BlockHoverTargets{
    // Outside every block shape, so providers fall back to their whole-block summary
    private static final Vec3 SUMMARY = new Vec3(-1, -1, -1);
    private static final String INDENT = "    ";
    private static volatile Function<BlockEntity, Vec3> locator = entity -> null;

    private BlockHoverTargets(){}

    // Installed by the client hover overlay; servers never resolve a hovered position
    public static void locator(Function<BlockEntity, Vec3> value){ locator = Objects.requireNonNull(value); }

    public static @Nullable Vec3 localHit(BlockEntity entity){ return entity == null ? null : locator.apply(entity); }

    // Add a provider's details beneath an equipment tooltip title; without sneaking only the title and hint are shown
    public static boolean appendTooltip(BlockEntity entity, List<Component> tooltip, boolean sneaking, Component title, Component hint){
        if(!(entity instanceof BlockHoverDetails provider)) return false;
        tooltip.add(TooltipComponents.goggleTitle(title));
        if(!sneaking){
            tooltip.add(Component.literal(INDENT).append(hint));
            return true;
        }
        Vec3 hit = localHit(entity);
        var details = provider.hoverDetails(hit == null ? SUMMARY : hit);
        if(details == null) return true;
        var lines = details.lines();
        for(int idx = 0; idx < lines.size(); idx++){
            if(idx == 0 && lines.get(idx).getString().equals(title.getString())) continue;
            tooltip.add(Component.literal(INDENT).append(lines.get(idx)));
        }
        return true;
    }
}
