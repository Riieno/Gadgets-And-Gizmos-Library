package com.rieno.gadgetsandgizmos.lib.client.ponder;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

// Reuse Ponder's held-key tooltip for an item's own client-side help surface
public final class PonderTooltipActions{
    public interface Action{
        boolean available(ItemStack stack, Screen origin);
        boolean open(ItemStack stack, Screen origin);
    }

    private static final Map<ResourceLocation, Action> ACTIONS = new LinkedHashMap<>();
    private PonderTooltipActions(){}

    // Register an explicit replacement for this item's Ponder destination without adding a scene
    public static void register(ResourceLocation item, Action action){
        Objects.requireNonNull(item);
        Objects.requireNonNull(action);
        if(ACTIONS.putIfAbsent(item, action) != null) throw new IllegalArgumentException("Duplicate Ponder tooltip action: " + item);
    }

    public static boolean registered(ItemStack stack){ return action(stack) != null; }

    // Hide the hint when its destination cannot be opened from the current screen
    public static boolean available(ItemStack stack, Screen origin){
        var action = action(stack);
        return action != null && origin != null && action.available(stack, origin);
    }

    // Recheck availability after the hold completes, in case the screen or tutorial data changed
    public static boolean open(ItemStack stack, Screen origin){
        var action = action(stack);
        return action != null && origin != null && action.available(stack, origin) && action.open(stack, origin);
    }

    private static Action action(ItemStack stack){
        return stack == null || stack.isEmpty() ? null : ACTIONS.get(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }
}
