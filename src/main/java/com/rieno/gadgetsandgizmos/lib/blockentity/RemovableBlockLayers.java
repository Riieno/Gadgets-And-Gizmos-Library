package com.rieno.gadgetsandgizmos.lib.blockentity;

import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;

// Remove one contained layer while preserving the remaining block and its inventory
public interface RemovableBlockLayers{
    boolean hasRemovableLayer();
    @Nullable RemovedLayer removeTopLayer();

    // Keep the component item separate from its contents so mining can respect tool requirements
    record RemovedLayer(ItemStack component, List<ItemStack> contents){
        public RemovedLayer{
            component = component.copy();
            contents = contents.stream().filter(stack -> !stack.isEmpty()).map(ItemStack::copy).toList();
        }
        @Override public ItemStack component(){ return component.copy(); }
        @Override public List<ItemStack> contents(){ return contents.stream().map(ItemStack::copy).toList(); }
    }
}
