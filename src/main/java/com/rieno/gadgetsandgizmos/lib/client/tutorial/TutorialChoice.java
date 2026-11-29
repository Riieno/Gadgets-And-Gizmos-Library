package com.rieno.gadgetsandgizmos.lib.client.tutorial;

import net.minecraft.world.item.ItemStack;

// One selectable value for authoring dropdowns, with an optional item icon.
public record TutorialChoice(String value, String label, ItemStack icon){
    public TutorialChoice{
        value = value == null ? "" : value;
        label = label == null || label.isBlank() ? value : label;
        icon = icon == null ? ItemStack.EMPTY : icon;
    }
    public TutorialChoice(String value, String label){ this(value, label, ItemStack.EMPTY); }
    public static TutorialChoice of(String value){ return new TutorialChoice(value, value, ItemStack.EMPTY); }
}
