package com.rieno.gadgetsandgizmos.lib.interaction;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.TagKey;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.Tags;
import java.util.*;

public final class TaggedToolAccessChecks{
    private static int checks;
    public static void main(String[] args){
        net.neoforged.fml.loading.LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        var registry = (MappedRegistry<Item>)BuiltInRegistries.ITEM;
        var original = new HashMap<TagKey<Item>, List<Holder<Item>>>();
        registry.getTags().forEach(pair -> original.put(pair.getFirst(), pair.getSecond().stream().toList()));
        var wrench = Tags.Items.TOOLS_WRENCH;
        var empty = ItemStack.EMPTY;
        var ordinary = new ItemStack(Items.DIRT);
        var otherModWrench = new ItemStack(Items.STICK);
        var features = FeatureFlags.VANILLA_SET;
        try{
            check(!TaggedToolAccess.canUse(null, wrench, true), "Missing players cannot edit");
            check(!TaggedToolAccess.available(wrench, features), "An absent wrench tag does not require any optional mod classes");
            check(TaggedToolAccess.canUse(empty, empty, wrench, features, true), "Empty main hand is available when no wrench exists");
            check(TaggedToolAccess.canUse(empty, ordinary, wrench, features, true), "An occupied offhand leaves empty-main-hand editing available");
            check(!TaggedToolAccess.canUse(ordinary, empty, wrench, features, true), "An empty offhand does not turn an ordinary held item into a tool");
            check(!TaggedToolAccess.canUse(empty, empty, wrench, features, false), "Consumers must opt into the empty-hand fallback");
            registry.bindTags(Map.of(wrench, List.of()));
            check(TaggedToolAccess.canUse(empty, empty, wrench, features, true), "Empty tags permit the fallback after reload");
            registry.bindTags(Map.of(wrench, List.of(Items.STICK.builtInRegistryHolder())));
            check(TaggedToolAccess.available(wrench, features), "A third-party tagged tool is available even when it is not in the player's inventory");
            check(!TaggedToolAccess.canUse(empty, empty, wrench, features, true), "Available third-party wrenches disable the fallback");
            check(TaggedToolAccess.canUse(otherModWrench, empty, wrench, features, true), "A tagged wrench works in the main hand");
            check(TaggedToolAccess.canUse(ordinary, otherModWrench, wrench, features, false), "A tagged offhand wrench works without opting into fallback");
            check(!TaggedToolAccess.canUse(ordinary, empty, wrench, features, true), "Other held items cannot substitute for an available wrench");
            registry.bindTags(Map.of(wrench, List.of(Items.AIR.builtInRegistryHolder())));
            check(!TaggedToolAccess.available(wrench, features) && TaggedToolAccess.canUse(empty, empty, wrench, features, true), "Air entries do not count as obtainable tools");
            registry.bindTags(Map.of(wrench, List.of(Items.STICK.builtInRegistryHolder())));
            check(!TaggedToolAccess.available(wrench, net.minecraft.world.flag.FeatureFlagSet.of()), "Feature-disabled items do not block the fallback");
            check(TaggedToolAccess.available(wrench, features), "An enabled tagged item disables the fallback");
            registry.bindTags(Map.of(wrench, List.of()));
            check(TaggedToolAccess.canUse(empty, empty, wrench, features, true), "Removing the last wrench restores the fallback immediately");
        }finally{ registry.bindTags(original); }
        System.out.println("Tagged tool access checks passed: " + checks);
    }
    private static void check(boolean condition, String message){ if(!condition) throw new AssertionError(message); checks++; }
}
