package com.rieno.gadgetsandgizmos.lib.interaction;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.ItemStackHandler;
import java.util.List;
import java.util.Map;

public final class HoverInspectionChecks{
    private static int checks;
    public static void main(String[] args){
        net.neoforged.fml.loading.LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        var layout = new SlotInteractionLayout(List.of(
                new AABB(13D / 16, 2D / 16, -1D / 16, 14D / 16, 5D / 16, 1D / 16),
                new AABB(11D / 16, 2D / 16, -1D / 16, 12D / 16, 5D / 16, 1D / 16)));
        var lower = new ItemStackHandler(2); var upper = new ItemStackHandler(2);
        lower.setStackInSlot(0, new ItemStack(Items.DIAMOND)); upper.setStackInSlot(0, new ItemStack(Items.EMERALD));
        var layers = List.of(new SlottedInventoryInspection.Layer(lower, 0), new SlottedInventoryInspection.Layer(upper, .5D));
        for(Direction facing : List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST)){
            var slots = SlottedInventoryInspection.contents(layers, layout, facing);
            check(slots.size() == 2, "List only occupied slots from both inventories");
            Vec3 point = switch(facing){
                case EAST -> new Vec3(1 + 1D / 32, 3.5D / 16, 13.5D / 16);
                case SOUTH -> new Vec3(2.5D / 16, 3.5D / 16, 1 + 1D / 32);
                case WEST -> new Vec3(-1D / 32, 3.5D / 16, 2.5D / 16);
                default -> new Vec3(13.5D / 16, 3.5D / 16, -1D / 32);
            };
            var bottom = SlottedInventoryInspection.hovered(slots, point);
            check(bottom != null && bottom.layer() == 0 && bottom.index() == 0 && bottom.item().is(Items.DIAMOND), "Identify rotated lower partial");
            var top = SlottedInventoryInspection.hovered(slots, point.add(0, .5D, 0));
            check(top != null && top.layer() == 1 && top.item().is(Items.EMERALD), "Identify upper partial's own inventory");
            check(SlottedInventoryInspection.hovered(slots, new Vec3(.5D, .4D, .5D)) == null, "Body hits do not select a slot");
            var raised = SlottedInventoryInspection.contents(List.of(new SlottedInventoryInspection.Layer(lower, .5D)), layout, facing);
            check(SlottedInventoryInspection.hovered(raised, point) == null, "Raised modules have no lower ghost partial");
            check(SlottedInventoryInspection.hovered(raised, point.add(0, .5D, 0)) != null, "SCM-raised partial selection");
            ItemStack copy = bottom.item(); copy.setCount(0);
            check(bottom.item().is(Items.DIAMOND) && !lower.getStackInSlot(0).isEmpty(), "Inspection stacks are defensive copies");
        }
        var initial = SlottedInventoryInspection.contents(layers, layout, Direction.NORTH);
        lower.setStackInSlot(0, ItemStack.EMPTY);
        var changed = SlottedInventoryInspection.contents(layers, layout, Direction.NORTH);
        check(initial.size() == 2 && changed.size() == 1 && changed.getFirst().layer() == 1, "New frames reflect extraction without changing previous snapshots");
        check(SlottedInventoryInspection.hovered(changed, new Vec3(13.5D / 16, 3.5D / 16, 0)) == null, "Empty slots have no filled outline");
        System.out.println("Hover inspection checks passed: " + checks + " assertions");
    }
    private static void check(boolean value, String message){ if(!value) throw new AssertionError(message); checks++; }
}
