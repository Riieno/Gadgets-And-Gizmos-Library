package com.rieno.gadgetsandgizmos.lib.inventory;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import java.util.function.IntFunction;

// Route each visible slot to its current physical owner without copying saved inventories.
public record RoutedItemHandler(int slots, IntFunction<IItemHandlerModifiable> owner) implements IItemHandlerModifiable{
    private IItemHandlerModifiable handler(int slot){
        if(slot < 0 || slot >= slots) throw new IndexOutOfBoundsException(slot);
        return owner.apply(slot);
    }
    @Override public int getSlots(){ return slots; }
    // Menu code may shrink this view before committing it; keep routing on the old physical contents until set.
    @Override public ItemStack getStackInSlot(int slot){ return handler(slot).getStackInSlot(slot).copy(); }
    @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate){ return handler(slot).insertItem(slot,stack,simulate); }
    @Override public ItemStack extractItem(int slot, int amount, boolean simulate){ return handler(slot).extractItem(slot,amount,simulate); }
    @Override public int getSlotLimit(int slot){ return handler(slot).getSlotLimit(slot); }
    @Override public boolean isItemValid(int slot, ItemStack stack){ return handler(slot).isItemValid(slot,stack); }
    @Override public void setStackInSlot(int slot, ItemStack stack){ handler(slot).setStackInSlot(slot,stack); }
}
