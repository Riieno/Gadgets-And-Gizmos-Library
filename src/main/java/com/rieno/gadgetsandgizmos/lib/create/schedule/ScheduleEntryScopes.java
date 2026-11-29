package com.rieno.gadgetsandgizmos.lib.create.schedule;

import net.createmod.catnip.data.Pair;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

// Limit Create schedule instructions and conditions to the schedule items that can run them
public final class ScheduleEntryScopes{
    private static final Map<ResourceLocation, Predicate<ItemStack>> SCOPES = new ConcurrentHashMap<>();

    private ScheduleEntryScopes(){}

    // Offer an instruction or condition type only on schedule items accepted by the predicate
    public static void restrict(ResourceLocation typeId, Predicate<ItemStack> schedules){
        Objects.requireNonNull(typeId, "typeId");
        Objects.requireNonNull(schedules, "schedules");
        SCOPES.merge(typeId, schedules, Predicate::or);
    }

    // Check whether a schedule item may offer an entry type
    public static boolean allows(ResourceLocation typeId, ItemStack schedule){
        if(typeId == null) return true;
        Predicate<ItemStack> scope = SCOPES.get(typeId);
        return scope == null || scope.test(schedule == null ? ItemStack.EMPTY : schedule);
    }

    // Keep only the entry types a schedule item may offer, retaining their registered order
    public static <T> List<Pair<ResourceLocation, T>> filter(List<Pair<ResourceLocation, T>> types, ItemStack schedule){
        if(types == null || SCOPES.isEmpty()) return types;
        List<Pair<ResourceLocation, T>> res = new ArrayList<>(types.size());
        for(Pair<ResourceLocation, T> type : types) if(allows(type.getFirst(), schedule)) res.add(type);
        return res.size() == types.size() ? types : res;
    }
}
