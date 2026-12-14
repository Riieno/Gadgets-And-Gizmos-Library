package com.rieno.gadgetsandgizmos.lib.inventory;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;

// Transfer a single item without replacing occupied slots or changing inventory during prediction.
public final class SlotItemTransfers{
    private SlotItemTransfers(){}

    public static boolean insertOne(IItemHandler inventory, int slot, ItemStack hand, boolean consume, boolean simulate){
        if(slot < 0 || slot >= inventory.getSlots() || hand.isEmpty() || !inventory.getStackInSlot(slot).isEmpty()
                || !inventory.isItemValid(slot, hand)) return false;
        if(!inventory.insertItem(slot, hand.copyWithCount(1), true).isEmpty()) return false;
        if(simulate) return true;
        if(!inventory.insertItem(slot, hand.copyWithCount(1), false).isEmpty()) return false;
        if(consume) hand.shrink(1);
        return true;
    }

    public static ItemStack takeOne(IItemHandler inventory, int slot, boolean simulate){
        if(slot < 0 || slot >= inventory.getSlots()) return ItemStack.EMPTY;
        return inventory.extractItem(slot, 1, simulate);
    }

    public static boolean extractToPlayer(IItemHandler inventory, int slot, Player player, boolean client){
        ItemStack stack = takeOne(inventory, slot, client);
        if(stack.isEmpty()) return false;
        if(!client && !player.getInventory().add(stack)) player.drop(stack, false);
        return true;
    }
}
