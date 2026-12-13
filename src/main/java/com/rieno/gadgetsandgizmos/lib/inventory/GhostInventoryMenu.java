package com.rieno.gadgetsandgizmos.lib.inventory;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

// Keep filter slots independent of real player inventory and optional GUI implementations
public abstract class GhostInventoryMenu<T> extends AbstractContainerMenu{
    public Player player;
    public Inventory playerInventory;
    public T contentHolder;
    public ItemStackHandler ghostInventory;

    protected GhostInventoryMenu(MenuType<?> type, int id, Inventory inv, RegistryFriendlyByteBuf data){
        super(type, id);
        player = inv.player; playerInventory = inv;
        init(inv, createOnClient(data));
    }
    protected GhostInventoryMenu(MenuType<?> type, int id, Inventory inv, T content){
        super(type, id);
        init(inv, content);
    }
    protected void init(Inventory inv, T content){
        player = inv.player; playerInventory = inv; contentHolder = content;
        initAndReadInventory(content);
        addSlots();
    }
    protected void initAndReadInventory(T content){ ghostInventory = createGhostInventory(); }
    protected abstract T createOnClient(RegistryFriendlyByteBuf data);
    protected abstract ItemStackHandler createGhostInventory();
    protected abstract boolean allowRepeats();
    protected abstract void addSlots();
    protected abstract void saveData(T content);

    protected void addPlayerSlots(int x, int y){
        for(int row = 0; row < 3; row++) for(int col = 0; col < 9; col++)
            addSlot(createPlayerSlot(playerInventory, col + row * 9 + 9, x + col * 18, y + row * 18));
        for(int col = 0; col < 9; col++) addSlot(createPlayerSlot(playerInventory, col, x + col * 18, y + 58));
    }
    protected Slot createPlayerSlot(Inventory inv, int idx, int x, int y){ return new Slot(inv, idx, x, y); }
    private boolean ghost(Slot slot){ return slot instanceof SlotItemHandler itemSlot && itemSlot.getItemHandler() == ghostInventory; }

    // Copy filter choices without taking, consuming or dropping the carried stack
    @Override public void clicked(int idx, int btn, ClickType type, Player player){
        if(idx < 0 || idx >= slots.size() || !ghost(slots.get(idx))){ super.clicked(idx, btn, type, player); return; }
        Slot slot = slots.get(idx);
        if((player == null || player.level().isClientSide) && !slot.isActive()) return;
        ItemStack stack = getCarried();
        if(type == ClickType.THROW || type == ClickType.QUICK_MOVE || stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else if(type == ClickType.PICKUP || type == ClickType.CLONE
                || type == ClickType.QUICK_CRAFT && getQuickcraftHeader(btn) == 1){
            if(!slot.mayPlace(stack)) return;
            if(!allowRepeats()) for(int pos = 0; pos < ghostInventory.getSlots(); pos++){
                if(pos != slot.getSlotIndex() && ItemStack.isSameItemSameComponents(ghostInventory.getStackInSlot(pos), stack)) return;
            }
            slot.set(stack.copyWithCount(1));
        }
    }
    public void clearContents(){ for(int idx = 0; idx < ghostInventory.getSlots(); idx++) ghostInventory.setStackInSlot(idx, ItemStack.EMPTY); }
    @Override public boolean canTakeItemForPickAll(ItemStack stack, Slot slot){ return !ghost(slot) && super.canTakeItemForPickAll(stack, slot); }
    @Override public boolean canDragTo(Slot slot){ return ghost(slot) || super.canDragTo(slot); }
    @Override public ItemStack quickMoveStack(Player player, int idx){ return ItemStack.EMPTY; }
    @Override public void removed(Player player){ if(!player.level().isClientSide) saveData(contentHolder); super.removed(player); }
    @Override public boolean stillValid(Player player){
        if(contentHolder == null) return false;
        if(contentHolder instanceof com.rieno.gadgetsandgizmos.lib.blockentity.SyncedBlockEntity synced) return synced.canPlayerUse(player);
        return !(contentHolder instanceof BlockEntity be) || !be.isRemoved() && player.distanceToSqr(be.getBlockPos().getCenter()) <= 64;
    }
}
