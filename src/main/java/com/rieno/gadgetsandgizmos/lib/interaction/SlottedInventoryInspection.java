package com.rieno.gadgetsandgizmos.lib.interaction;

import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;

// Inspect occupied slots using the same facing and layer offsets as physical interactions
public final class SlottedInventoryInspection{
    private SlottedInventoryInspection(){}
    public record Layer(IItemHandler inventory, double heightOffset){}
    public record Slot(int layer, int index, ItemStack item, VoxelShape shape){
        public Slot{ item = item.copy(); }
        @Override public ItemStack item(){ return item.copy(); }
    }
    public static List<Slot> contents(List<Layer> layers, SlotInteractionLayout layout, Direction facing){
        List<Slot> slots = new ArrayList<>();
        for(int layer = 0; layer < layers.size(); layer++){
            var source = layers.get(layer);
            int count = Math.min(source.inventory().getSlots(), layout.slots().size());
            for(int index = 0; index < count; index++){
                var stack = source.inventory().getStackInSlot(index);
                if(!stack.isEmpty()) slots.add(new Slot(layer, index, stack, layout.shape(index, facing, source.heightOffset())));
            }
        }
        return List.copyOf(slots);
    }
    public static @Nullable Slot hovered(List<Slot> slots, Vec3 localHit){
        for(var slot : slots) for(var box : slot.shape().toAabbs()){
            if(box.inflate(0.0001D).contains(localHit)) return slot;
        }
        return null;
    }
}
