package com.rieno.gadgetsandgizmos.lib.tooltip;

import com.simibubi.create.foundation.item.ItemDescription;
import net.createmod.catnip.lang.FontHelper;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;

import java.util.List;

// Load Create's description renderer only when its optional module is available
public final class CreateDescriptions{
    private CreateDescriptions(){}

    public static void append(Item item, List<Component> lines){
        ItemDescription description = ItemDescription.create(item, FontHelper.Palette.GRAY_AND_WHITE);
        if(description == null || description.getCurrentLines().isEmpty()) return;
        lines.add(CommonComponents.EMPTY);
        lines.addAll(description.getCurrentLines());
    }
}
