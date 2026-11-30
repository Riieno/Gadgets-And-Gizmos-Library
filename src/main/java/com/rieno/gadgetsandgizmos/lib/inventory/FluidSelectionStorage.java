package com.rieno.gadgetsandgizmos.lib.inventory;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

// Share fuel, pump and bucket selections with storage supplied through adapters
public interface FluidSelectionStorage extends LocalResourceStorage, FuelResourceStorage, FluidExtractionPolicy{
    String fuelFluid();
    String pumpFluid();
    void selectFluid(boolean fuel, String id);

    static FluidSelectionStorage find(BlockEntity target){
        var storage = LocalResourceStorages.find(target);
        return storage instanceof FluidSelectionStorage selected ? selected : null;
    }

    static String registeredFluid(String value){
        if(value == null || value.isBlank()) return "";
        var id = ResourceLocation.tryParse(value.strip());
        if(id == null || !BuiltInRegistries.FLUID.containsKey(id) || BuiltInRegistries.FLUID.get(id) == Fluids.EMPTY){
            throw new IllegalArgumentException("Choose a registered fluid");
        }
        return id.toString();
    }

    static boolean matches(String selected, FluidStack stack){
        return !stack.isEmpty() && (selected.isEmpty()
                || selected.equals(BuiltInRegistries.FLUID.getKey(stack.getFluid()).toString()));
    }

    @Override default boolean allowsFluidExtraction(FluidStack stack){ return matches(pumpFluid(), stack); }

    @Override default ResourceRouting.Pool fuelResources(){
        var handlers = localResources().fluids().stream().<IFluidHandler>map(handler ->
                new FilteredFluidHandler(() -> handler, stack -> matches(fuelFluid(), stack))).toList();
        return new ResourceRouting.Pool(java.util.List.of(), handlers, java.util.List.of());
    }

    // Fill from the connected network while retaining the entry container's selected pump fluid
    static IFluidHandler bucketHandler(BlockEntity target){
        var storage = find(target);
        if(storage == null) return null;
        var network = new ContainerNetworkAccess(target);
        return new FilteredFluidHandler(() -> network, storage::allowsFluidExtraction, false);
    }
}
