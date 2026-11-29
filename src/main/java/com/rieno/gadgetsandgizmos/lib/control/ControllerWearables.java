package com.rieno.gadgetsandgizmos.lib.control;

import com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import java.util.List;

// Resolve shared equipment and select one controller client for its overlays
public final class ControllerWearables{
    private static List<Item> items;
    private ControllerWearables(){}

    // Enumerate registered equipment after item registration has completed
    public static synchronized List<Item> items(){
        if(items == null) items = BuiltInRegistries.ITEM.stream().filter(item -> item instanceof ControllerWearable).toList();
        return items;
    }

    // Prefer the bound controller over the item owner when both clients are installed
    public static String activeOwner(ItemStack stack, Level level){
        if(stack == null || stack.isEmpty()) return "";
        var binding = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag()
                .getCompound("CreateThrustersControllerBinding");
        if(level != null && binding.contains("X") && binding.contains("Y") && binding.contains("Z")){
            var scope = binding.hasUUID("SubLevel") ? binding.getUUID("SubLevel") : null;
            var pos = new BlockPos(binding.getInt("X"), binding.getInt("Y"), binding.getInt("Z"));
            var be = WorldSpaces.loadedBlockEntity(level, scope, pos);
            if(be instanceof ControlComputer) return BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()).getNamespace();
        }
        String owner = binding.getString("ControllerOwner");
        return owner.isBlank() ? BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace() : owner;
    }
}
