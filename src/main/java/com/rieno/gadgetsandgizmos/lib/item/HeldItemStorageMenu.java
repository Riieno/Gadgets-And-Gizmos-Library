package com.rieno.gadgetsandgizmos.lib.item;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import java.util.function.Predicate;

// Edit a held item's single removable slot through normal server-owned inventory transactions.
public class HeldItemStorageMenu extends AbstractContainerMenu{
    public record Layout(int storageX, int storageY, int inventoryX, int inventoryY, int hotbarY){
        public static final Layout DEFAULT = new Layout(80, 36, 8, 96, 154);
    }
    protected final Inventory inventory;
    protected final InteractionHand hand;
    private final ItemStack carrier;
    private final int heldSlot;

    public HeldItemStorageMenu(MenuType<?> type, int id, Inventory inventory, InteractionHand hand, Predicate<ItemStack> accepts){
        this(type, id, inventory, hand, accepts, Layout.DEFAULT);
    }

    public HeldItemStorageMenu(MenuType<?> type, int id, Inventory inventory, InteractionHand hand,
            Predicate<ItemStack> accepts, Layout layout){
        super(type, id);
        this.inventory = inventory;
        this.hand = hand;
        this.carrier = inventory.player.getItemInHand(hand);
        this.heldSlot = hand == InteractionHand.MAIN_HAND ? inventory.selected : 40;
        SimpleContainer storage = new SimpleContainer(1){
            @Override public void setChanged(){
                super.setChanged();
                HeldItemStorageMenu.this.storageChanged(getItem(0));
                ItemStorageData.insert(carrier, getItem(0));
                inventory.setChanged();
            }
        };
        ItemStack inserted = ItemStorageData.inserted(carrier);
        storage.setItem(0, inserted);
        addSlot(new Slot(storage, 0, layout.storageX(), layout.storageY()){
            @Override public boolean mayPlace(ItemStack stack){ return accepts.test(stack); }
            @Override public int getMaxStackSize(){ return 1; }
        });
        for(int row = 0; row < 3; row++) for(int column = 0; column < 9; column++) addPlayerSlot(column + row * 9 + 9, layout.inventoryX() + column * 18, layout.inventoryY() + row * 18);
        for(int column = 0; column < 9; column++) addPlayerSlot(column, layout.inventoryX() + column * 18, layout.hotbarY());
    }

    private void addPlayerSlot(int index, int x, int y){
        addSlot(new Slot(inventory, index, x, y){
            @Override public boolean mayPickup(Player player){ return index != heldSlot; }
            @Override public boolean mayPlace(ItemStack stack){ return index != heldSlot; }
        });
    }

    public ItemStack carrier(){ return carrier; }
    public InteractionHand hand(){ return hand; }
    public boolean hasStorage(){ return getSlot(0).hasItem(); }
    protected void storageChanged(ItemStack storage){}

    @Override public boolean stillValid(Player player){ return player.isAlive() && player.getItemInHand(hand) == carrier; }

    @Override public void clicked(int slot, int button, ClickType type, Player player){
        if(type == ClickType.SWAP && button == heldSlot) return;
        super.clicked(slot, button, type, player);
    }

    @Override public ItemStack quickMoveStack(Player player, int index){
        Slot slot = slots.get(index);
        if(!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack source = slot.getItem();
        ItemStack original = source.copy();
        if(index == 0){
            if(!moveItemStackTo(source, 1, slots.size(), true)) return ItemStack.EMPTY;
        }else{
            if(!getSlot(0).mayPlace(source) || !moveItemStackTo(source, 0, 1, false)) return ItemStack.EMPTY;
        }
        if(source.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, source);
        return original;
    }
}
