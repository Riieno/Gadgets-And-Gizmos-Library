package com.rieno.gadgetsandgizmos.lib.control;

import com.rieno.gadgetsandgizmos.lib.multiblock.ConnectedBlockGroup;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.List;

// Let control computers consume upgrade storage, topology and physical interactions from any addon
public interface UpgradeModule{
    default boolean enabled(){ return true; }
    IItemHandler inventory();
    default List<? extends IItemHandler> inventories(){ return List.of(inventory()); }
    default int moduleCount(){ return inventories().size(); }
    // Untracked providers retain live slot checks; observable inventories publish their mutation counter
    default long inventoryRevision(){ return Long.MIN_VALUE; }
    // Expose installed target media without treating it as script or hardware storage.
    default List<ItemStack> targetMedia(){ return List.of(); }
    default void mediaUsage(int layer, int slot, int status){}
    ConnectedBlockGroup multiblock();
    List<ItemStack> contentsDrops();
    boolean interact(Player player, InteractionHand hand, BlockHitResult hit);
}
