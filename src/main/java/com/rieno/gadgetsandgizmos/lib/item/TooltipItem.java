package com.rieno.gadgetsandgizmos.lib.item;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.Arrays;
import java.util.List;

// Keep translated item details visible alongside the item's normal component tooltips
public class TooltipItem extends Item{
    private final List<Component> lines;

    public TooltipItem(Properties properties, Component... lines){
        super(properties);
        this.lines = Arrays.stream(lines).<Component>map(Component::copy).toList();
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tooltip, TooltipFlag flag){
        super.appendHoverText(stack, ctx, tooltip, flag);
        for(Component line : lines) tooltip.add(line.copy());
    }
}
