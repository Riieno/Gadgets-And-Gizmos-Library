package com.rieno.gadgetsandgizmos.lib.item;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import java.util.List;

// Keep removable stacks in vanilla container components and write data back to their carrier.
public final class ItemStorageData{
    private ItemStorageData(){}

    public static ItemStack inserted(ItemStack carrier){
        return carrier.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyOne();
    }

    public static void insert(ItemStack carrier, ItemStack storage){
        if(storage.isEmpty()) carrier.remove(DataComponents.CONTAINER);
        else carrier.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(storage.copyWithCount(1))));
    }

    public static ItemStack resolve(ItemStack carrier){
        if(carrier == null || carrier.isEmpty()) return ItemStack.EMPTY;
        return carrier.getItem() instanceof RemovableItemStorage source ? source.storageItem(carrier) : carrier;
    }

    public static CompoundTag read(ItemStack carrier){
        return resolve(carrier).getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
    }

    // Read-only callers can inspect metadata without copying an existing direct-storage payload.
    @SuppressWarnings("deprecation")
    public static CompoundTag view(ItemStack carrier){
        return resolve(carrier).getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).getUnsafe();
    }

    public static void write(ItemStack carrier, CompoundTag data){
        ItemStack storage = resolve(carrier);
        if(storage.isEmpty()) return;
        storage.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        if(carrier.getItem() instanceof RemovableItemStorage source) source.storageItem(carrier, storage);
    }
}
