package com.rieno.gadgetsandgizmos.lib.client.tooltip;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import java.util.List;

// Add caller-owned descriptions to books which actually store the requested enchantment
public final class EnchantedBookTooltips{
    private EnchantedBookTooltips(){}

    public static boolean appendDescription(ItemStack stack, ResourceKey<Enchantment> enchantment,
                                            Component description, List<Component> tooltip){
        if(!stack.is(Items.ENCHANTED_BOOK)) return false;
        var stored = stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY);
        if(stored.entrySet().stream().noneMatch(entry -> entry.getKey().is(enchantment) && entry.getIntValue() > 0)) return false;
        if(tooltip.stream().anyMatch(line -> line.getString().equals(description.getString()))) return false;
        return tooltip.add(description);
    }
}
