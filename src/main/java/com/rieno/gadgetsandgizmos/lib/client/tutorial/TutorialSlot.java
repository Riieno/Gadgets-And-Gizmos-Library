package com.rieno.gadgetsandgizmos.lib.client.tutorial;

import com.mojang.datafixers.util.Pair;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

// A sandbox slot over instanced storage. It keeps the original slot's position and placement rules,
// but items placed here never reach the real inventory or block, so tutorials cannot give or duplicate items.
public final class TutorialSlot extends Slot{
    private final Slot original;
    private final boolean player;

    // Use its own one-item storage
    public TutorialSlot(Slot original){ this(original, new SimpleContainer(1), 0); }

    // Use one slot of a sandbox container that other tutorial slots and the menu itself may share
    public TutorialSlot(Slot original, Container storage, int containerSlot){
        super(storage, containerSlot, original.x, original.y);
        this.original = original;
        this.player = original.container instanceof Inventory || original instanceof TutorialSlot slot && slot.player;
        this.index = original.index;
    }
    // True when this slot stands in for one of the player's inventory slots
    public boolean playerSlot(){ return player; }
    public Slot original(){ return original; }

    @Override public boolean mayPlace(ItemStack stack){
        try{ return original.mayPlace(stack); }
        catch(RuntimeException err){ return false; }
    }
    @Override public boolean mayPickup(Player player){
        try{ return original.mayPickup(player); }
        catch(RuntimeException err){ return true; }
    }
    @Override public int getMaxStackSize(){ return original.getMaxStackSize(); }
    @Override public int getMaxStackSize(ItemStack stack){ return Math.min(original.getMaxStackSize(), stack.getMaxStackSize()); }
    @Override public boolean isActive(){ return original.isActive(); }
    @Override public boolean isHighlightable(){ return original.isHighlightable(); }
    @Override public boolean isFake(){ return original.isFake(); }
    @Override public boolean allowModification(Player player){ return true; }
    @Override public Pair<ResourceLocation, ResourceLocation> getNoItemIcon(){ return original.getNoItemIcon(); }
}
