package com.rieno.gadgetsandgizmos.lib.inventory;

import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.SlotItemHandler;

// Expose safe ghost-slot selection to optional recipe viewers without sharing their APIs
public final class GhostSlotSelection{
    private GhostSlotSelection(){}

    public static boolean contains(AbstractContainerMenu menu, Slot slot){
        return menu instanceof GhostInventoryMenu<?> ghost && slot instanceof SlotItemHandler itemSlot
                && itemSlot.getItemHandler() == ghost.ghostInventory && slot.isActive();
    }
    public static boolean accept(AbstractContainerMenu menu, Slot slot, ItemStack stack){
        if(!contains(menu, slot) || stack.isEmpty() || !slot.mayPlace(stack)) return false;
        slot.set(stack.copyWithCount(1));
        slot.setChanged();
        return true;
    }
}
