package com.rieno.gadgetsandgizmos.lib.interaction;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

// Share tool eligibility between client gestures and authoritative server edits.
public final class TaggedToolAccess{
    private TaggedToolAccess(){}
    public static boolean canUse(Player player, TagKey<Item> tools, boolean emptyHandFallback){
        return player != null && canUse(player.getMainHandItem(), player.getOffhandItem(), tools,
                player.level().enabledFeatures(), emptyHandFallback);
    }
    public static boolean canUse(ItemStack mainHand, ItemStack offHand, TagKey<Item> tools,
                                 FeatureFlagSet features, boolean emptyHandFallback){
        if(matches(mainHand, tools, features) || matches(offHand, tools, features)) return true;
        return emptyHandFallback && mainHand.isEmpty() && !available(tools, features);
    }
    // Re-read synchronized tags so datapack reloads and server changes take effect immediately.
    public static boolean available(TagKey<Item> tools, FeatureFlagSet features){
        var entries = BuiltInRegistries.ITEM.getTag(tools);
        return entries.isPresent() && entries.get().stream()
                .anyMatch(holder -> holder.value() != Items.AIR && holder.value().isEnabled(features));
    }
    private static boolean matches(ItemStack stack, TagKey<Item> tools, FeatureFlagSet features){
        return !stack.isEmpty() && stack.is(tools) && stack.getItem().isEnabled(features);
    }
}
