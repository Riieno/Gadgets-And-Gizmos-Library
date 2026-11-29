package com.rieno.gadgetsandgizmos.lib.mixin;

import net.minecraft.core.NonNullList;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.inventory.DataSlot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import java.util.List;

// Reach a menu's data slots and slot sync lists so tutorial sandboxes can give it instanced slots and local data
@Mixin(AbstractContainerMenu.class)
public interface TutorialMenuDataAccess{
    @Accessor("dataSlots")
    List<DataSlot> gadgetsngizmos$dataSlots();
    @Accessor("lastSlots")
    NonNullList<ItemStack> gadgetsngizmos$lastSlots();
    @Accessor("remoteSlots")
    NonNullList<ItemStack> gadgetsngizmos$remoteSlots();
}
