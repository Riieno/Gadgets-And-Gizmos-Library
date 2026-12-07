package com.rieno.gadgetsandgizmos.lib.graph;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

// Keep graph frequency items compatible with saved IDs, item components and input defaults
public final class GraphFrequencyData{
    private GraphFrequencyData(){}

    // An explicitly empty choice must not restore an older controller binding
    public static boolean hasSelection(CompoundTag data){
        return data != null && (hasItems(data) || payload(data).contains("Value", Tag.TAG_STRING));
    }

    public static ItemStack read(CompoundTag data, String property, HolderLookup.Provider registries){
        if(data == null || !validProperty(property)) return ItemStack.EMPTY;
        if(registries != null && data.contains(property + "Stack", Tag.TAG_COMPOUND)){
            ItemStack stack = ItemStack.parseOptional(registries, data.getCompound(property + "Stack"));
            if(!stack.isEmpty()) return stack.copyWithCount(1);
        }
        String id = data.getString(property);
        if(!hasItems(data)){
            String[] pair = payload(data).getString("Value").split("\\|", -1);
            int idx = "FrequencyFirst".equals(property) ? 0 : 1;
            id = idx < pair.length ? pair[idx] : "";
        }
        ResourceLocation location = ResourceLocation.tryParse(id);
        return location == null ? ItemStack.EMPTY
                : BuiltInRegistries.ITEM.getOptional(location).map(ItemStack::new).orElse(ItemStack.EMPTY);
    }

    public static void write(CompoundTag data, String property, ItemStack stack, HolderLookup.Provider registries){
        if(data == null || !validProperty(property)) return;
        ItemStack copy = stack == null ? ItemStack.EMPTY : stack.copyWithCount(1);
        data.putString(property, copy.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(copy.getItem()).toString());
        if(copy.isEmpty() || registries == null) data.remove(property + "Stack");
        else data.put(property + "Stack", copy.saveOptional(registries));
    }

    // Snapshot a legacy binding only when the graph has never stored a frequency choice
    public static boolean inherit(CompoundTag data, ItemStack first, ItemStack second, HolderLookup.Provider registries){
        if(data == null || hasSelection(data) || first.isEmpty() && second.isEmpty()) return false;
        write(data, "FrequencyFirst", first, registries);
        write(data, "FrequencySecond", second, registries);
        return true;
    }

    private static boolean validProperty(String property){
        return "FrequencyFirst".equals(property) || "FrequencySecond".equals(property);
    }

    private static boolean hasItems(CompoundTag data){
        return data.contains("FrequencyFirst") || data.contains("FrequencySecond")
                || data.contains("FrequencyFirstStack") || data.contains("FrequencySecondStack");
    }

    private static CompoundTag payload(CompoundTag data){
        return data.getCompound("Defaults").getCompound("frequency").getCompound("Payload");
    }
}
