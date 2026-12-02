package com.rieno.gadgetsandgizmos.lib.item;

import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;

// Inspect stored enchantments without resolving client tooltip classes
public final class EnchantmentItems{
    private EnchantmentItems(){}
    public static boolean stores(ItemStack stack, ResourceKey<Enchantment> key){
        if(!stack.is(Items.ENCHANTED_BOOK)) return false;
        var stored = stack.get(DataComponents.STORED_ENCHANTMENTS);
        return stored != null && stored.entrySet().stream().anyMatch(entry -> entry.getKey().is(key) && entry.getIntValue() > 0);
    }
}
