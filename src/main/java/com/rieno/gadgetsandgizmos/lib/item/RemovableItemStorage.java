package com.rieno.gadgetsandgizmos.lib.item;

import net.minecraft.world.item.ItemStack;

// Route an item's data to removable media while preserving direct-storage items.
public interface RemovableItemStorage{
    ItemStack storageItem(ItemStack carrier);
    void storageItem(ItemStack carrier, ItemStack storage);
}
