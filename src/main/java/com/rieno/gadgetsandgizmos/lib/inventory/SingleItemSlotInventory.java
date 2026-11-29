package com.rieno.gadgetsandgizmos.lib.inventory;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.function.BiPredicate;
import java.util.function.IntConsumer;

// Store one item per slot and route hand insertion through caller-owned upgrade rules
public final class SingleItemSlotInventory extends ItemStackHandler{
    private final BiPredicate<Integer, ItemStack> allowed;
    private final IntConsumer changed;

    public SingleItemSlotInventory(int slots, BiPredicate<Integer, ItemStack> allowed, IntConsumer changed){
        super(slots);
        this.allowed = java.util.Objects.requireNonNull(allowed);
        this.changed = java.util.Objects.requireNonNull(changed);
    }

    @Override public int getSlotLimit(int slot){ return 1; }
    @Override public boolean isItemValid(int slot, ItemStack stack){ return allowed.test(slot, stack); }
    @Override protected void onContentsChanged(int slot){ changed.accept(slot); }

    @Override public void setStackInSlot(int slot, ItemStack stack){
        if(stack.getCount() > 1) throw new IllegalArgumentException("Only one item fits in a slot");
        super.setStackInSlot(slot, stack);
    }

    // Keep the configured slot count authoritative when reading saved or imported data
    @Override public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag){
        int size = getSlots();
        CompoundTag data = tag.copy();
        data.putInt("Size", size);
        super.deserializeNBT(provider, data);
        for(int idx = 0; idx < size; idx++){
            ItemStack stack = stacks.get(idx);
            if(stack.getCount() > 1) stacks.set(idx, stack.copyWithCount(1));
        }
    }

    public int matchingSlot(ItemStack stack){
        if(stack.isEmpty()) return -1;
        for(int idx = 0; idx < getSlots(); idx++){
            if(getStackInSlot(idx).isEmpty() && isItemValid(idx, stack)) return idx;
        }
        return -1;
    }

    // Simulate client interactions while only the server changes inventory or the player's hand
    public boolean insertFromHand(Player player, ItemStack stack, boolean client){
        int slot = matchingSlot(stack);
        if(slot < 0) return false;
        if(!client && insertItem(slot, stack.copyWithCount(1), false).isEmpty()
                && !player.isCreative()) stack.shrink(1);
        return true;
    }

    public boolean extractToPlayer(int slot, Player player, boolean client){
        if(slot < 0 || slot >= getSlots() || getStackInSlot(slot).isEmpty()) return false;
        if(!client){
            ItemStack stack = extractItem(slot, 1, false);
            if(!player.getInventory().add(stack)) player.drop(stack, false);
        }
        return true;
    }
}
