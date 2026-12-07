package com.rieno.gadgetsandgizmos.lib.tooltip;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.rieno.gadgetsandgizmos.lib.compat.MixinCompatibility;
import com.rieno.gadgetsandgizmos.lib.compat.OptionalModules;
import net.minecraft.locale.Language;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

// Build reusable tooltip components from block identity and boolean state
public final class TooltipComponents {
    // Prevent instantiation of the tooltip component helper
    private TooltipComponents() {
    }

    // Reserve Create's standard four-space gutter for the equipment overlay icon
    public static Component goggleTitle(Component title){
        return Component.literal("    ").append(title.copy());
    }

    // Get the translated block title with room for the equipment overlay icon
    public static Component blockTitle(BlockState state) {
        return goggleTitle(state.getBlock().getName().copy().withStyle(ChatFormatting.GOLD));
    }

    // Get a green or red status value
    public static Component status(boolean active, Component activeText, Component inactiveText) {
        return (active ? activeText : inactiveText).copy()
                .withStyle(active ? ChatFormatting.GREEN : ChatFormatting.RED);
    }

    // Add a shared tooltip line once while preserving existing descriptions and formatting
    public static void appendOnce(List<Component> lines, Component line){
        if(!lines.contains(line)) lines.add(line);
    }

    // Append the owning item's translated Create description and modifier-key hints
    public static void appendCreateDescription(Item item, List<Component> lines){
        if(MixinCompatibility.isModLoaded("create")){
            OptionalModules.invoke("com.rieno.gadgetsandgizmos.lib.tooltip.CreateDescriptions", "append", item, lines);
            return;
        }
        String key = item.getDescriptionId() + ".tooltip.summary";
        if(!Language.getInstance().has(key)) return;
        lines.add(CommonComponents.EMPTY);
        lines.add(Component.literal(Language.getInstance().getOrDefault(key).replace("_", ""))
                .withStyle(ChatFormatting.GRAY));
    }
}
