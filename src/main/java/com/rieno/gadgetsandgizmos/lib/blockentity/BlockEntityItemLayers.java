package com.rieno.gadgetsandgizmos.lib.blockentity;

import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import java.util.List;

// Describe contained items in model-local coordinates, including orientation and nonuniform scale
public interface BlockEntityItemLayers{
    List<ItemLayer> itemLayers();
    record ItemLayer(ItemStack stack, Vec3 center, Direction facing, Vec3 scale, float pitch){
        public ItemLayer{ stack = stack.copy(); }
        @Override public ItemStack stack(){ return stack.copy(); }
    }
}
