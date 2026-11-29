package com.rieno.gadgetsandgizmos.lib.multiblock;

import com.rieno.gadgetsandgizmos.lib.multiblock.ConnectedBlockGroup;
import com.rieno.gadgetsandgizmos.lib.interaction.SlotInteractionLayout;
import com.rieno.gadgetsandgizmos.lib.inventory.SingleItemSlotInventory;
import com.rieno.gadgetsandgizmos.lib.discovery.ControllerDiscoveryRegistry;
import com.rieno.gadgetsandgizmos.lib.discovery.ControllerDiscoveryService;
import com.rieno.gadgetsandgizmos.lib.discovery.ControllerDiscoveryKind;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.HashSet;
import java.util.Set;
import java.util.List;

public final class ComputeModuleChecks{
    private static int assertions;
    public static void main(String[] args){
        net.neoforged.fml.loading.LoadingModList.of(List.of(), List.of(), List.of(), List.of(), java.util.Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        topology();
        geometry();
        inventory();
        discovery();
        layeredModules();
        removedLayers();
        requirements();
        System.out.println("Compute module checks passed: " + assertions + " assertions");
    }
    private static void topology(){
        Set<BlockPos> blocks = new HashSet<>(List.of(new BlockPos(0,0,0),new BlockPos(1,0,0),
                new BlockPos(1,1,0),new BlockPos(1,2,0),new BlockPos(2,2,0),new BlockPos(3,3,0)));
        var group = ConnectedBlockGroup.discover(BlockPos.ZERO, pos -> true, blocks::contains, 64);
        check(group.size()==5 && group.sizeX()==3 && group.sizeY()==3 && group.sizeZ()==1, "Irregular connected volume counts actual modules");
        check(group.complete() && !group.members().contains(new BlockPos(3,3,0)), "Diagonal contacts do not join");
        var opposite = ConnectedBlockGroup.discover(new BlockPos(2,2,0), pos -> true, blocks::contains, 64);
        check(group.equals(opposite), "Any linked member resolves the same group");
        blocks.remove(new BlockPos(1,1,0));
        check(ConnectedBlockGroup.discover(BlockPos.ZERO,pos -> true,blocks::contains,64).size()==2,"Breaking a bridge splits a group");
        blocks.add(new BlockPos(1,1,0));
        check(ConnectedBlockGroup.discover(BlockPos.ZERO,pos -> true,blocks::contains,64).size()==5,"Replacing a bridge rejoins a group");
        var limited=ConnectedBlockGroup.discover(BlockPos.ZERO,pos -> true,blocks::contains,2);
        check(limited.size()==2 && !limited.complete(),"Oversized groups report partial discovery");
        var unavailable=ConnectedBlockGroup.discover(BlockPos.ZERO,pos -> pos.getX()!=1,pos -> {check(pos.getX()!=1,"Never inspect an unloaded position");return blocks.contains(pos);},64);
        check(unavailable.size()==1 && !unavailable.complete(),"Unloaded boundaries are explicit");
        var empty=ConnectedBlockGroup.discover(new BlockPos(10,0,0),pos -> true,blocks::contains,64);
        check(empty.size()==0 && empty.sizeX()==0,"Missing seed has no fabricated members");
        boolean immutable=false;
        try{group.members().add(BlockPos.ZERO);}catch(UnsupportedOperationException expected){immutable=true;}
        check(immutable,"Topology snapshots are immutable");
    }
    private static void geometry(){
        var layout=new SlotInteractionLayout(List.of(new AABB(13D/16,2D/16,-1D/16,14D/16,5D/16,1D/16)));
        for(Direction facing : Direction.Plane.HORIZONTAL){
            var shape=layout.shape(0,facing,0);
            Vec3 point=shape.bounds().getCenter();
            check(layout.slotAt(point,facing,0)==0,"Facing-correct partial hit: "+facing);
            check(layout.slotAt(point.add(0,.5,0),facing,.5)==0,"Packed mount offset: "+facing);
            check(layout.slotAt(point.add(0,.5,0),facing,0)==-1,"Unshifted mount rejects packed slot: "+facing);
        }
        check(layout.shape(0,Direction.EAST,0).bounds().maxX>1,"East-facing installed part projects east");
        check(layout.shape(0,Direction.SOUTH,0).bounds().maxZ>1,"South-facing installed part projects south");
        check(layout.slotAt(new Vec3(.5,.9,.5),Direction.NORTH,0)==-1,"Body clicks do not extract a slot");
    }
    private static void inventory(){
        int[] changes={0};
        var inventory=new SingleItemSlotInventory(5,(slot,stack)->slot==2 && stack.is(Items.REDSTONE),slot->changes[0]++);
        check(inventory.matchingSlot(new ItemStack(Items.REDSTONE,64))==2,"Upgrades route by slot policy");
        var remaining=inventory.insertItem(2,new ItemStack(Items.REDSTONE,64),false);
        check(remaining.getCount()==63 && inventory.getStackInSlot(2).getCount()==1,"A slot consumes exactly one item");
        check(inventory.matchingSlot(new ItemStack(Items.REDSTONE))==-1,"Occupied slots refuse another upgrade");
        check(inventory.insertItem(0,new ItemStack(Items.REDSTONE),false).getCount()==1,"Wrong slots refuse an upgrade");
        check(inventory.insertItem(2,new ItemStack(Items.DIAMOND),false).getCount()==1,"Wrong item is not consumed");
        var provider=RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        var tag=inventory.serializeNBT(provider);
        var loaded=new SingleItemSlotInventory(5,(slot,stack)->false,slot->{});
        tag.putInt("Size",500);
        loaded.deserializeNBT(provider,tag);
        check(loaded.getSlots()==5 && loaded.getStackInSlot(2).is(Items.REDSTONE),"NBT preserves fixed slot count and installed items");
        check(loaded.extractItem(2,64,false).getCount()==1 && loaded.getStackInSlot(2).isEmpty(),"Removed tag assignments do not trap installed items");
        check(changes[0]==1,"Only successful insertion publishes a change");
        boolean rejected=false;
        try{inventory.setStackInSlot(4,new ItemStack(Items.DIAMOND,2));}catch(IllegalArgumentException expected){rejected=true;}
        check(rejected,"Direct writes enforce one-item capacity");
    }
    private static void discovery(){
        var id=ResourceLocation.parse("compute_checks:module");
        ControllerDiscoveryRegistry.register(id,ControllerDiscoveryKind.UPGRADE_MODULE);
        check(ControllerDiscoveryService.classifyKind(id)==ControllerDiscoveryKind.UPGRADE_MODULE,"Consumers classify their own block IDs");
        check(ControllerDiscoveryKind.byId("upgrade_module")==ControllerDiscoveryKind.UPGRADE_MODULE,"New kind has a stable serialized ID");
        boolean duplicate=false;
        try{ControllerDiscoveryRegistry.register(id,ControllerDiscoveryKind.MACHINE);}catch(IllegalArgumentException expected){duplicate=true;}
        check(duplicate,"Duplicate registrations fail");
    }
    private static void layeredModules(){
        var lower = new SingleItemSlotInventory(5, (slot, stack) -> true, slot -> {});
        var upper = new SingleItemSlotInventory(5, (slot, stack) -> true, slot -> {});
        var module = new com.rieno.gadgetsandgizmos.lib.control.UpgradeModule(){
            public net.neoforged.neoforge.items.IItemHandler inventory(){ return lower; }
            public List<SingleItemSlotInventory> inventories(){ return List.of(lower, upper); }
            public ConnectedBlockGroup multiblock(){ return ConnectedBlockGroup.discover(BlockPos.ZERO, pos -> true, BlockPos.ZERO::equals, 1); }
            public List<ItemStack> contentsDrops(){ return List.of(); }
            public boolean interact(net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand, net.minecraft.world.phys.BlockHitResult hit){ return false; }
        };
        check(module.moduleCount() == 2, "Packed modules count each independent inventory");
        lower.insertItem(0, new ItemStack(Items.DIAMOND), false);
        upper.insertItem(0, new ItemStack(Items.REDSTONE), false);
        check(lower.getStackInSlot(0).is(Items.DIAMOND) && upper.getStackInSlot(0).is(Items.REDSTONE), "Packed inventories retain separate contents");
        check(module.inventories().stream().allMatch(storage -> storage.getSlots() == 5 && storage.getSlotLimit(0) == 1), "Each packed module retains five single-item slots");
        check(module.multiblock().size() == 1 && module.moduleCount() == 2, "Occupied positions and physical module counts stay distinct");
    }

    private static void removedLayers(){
        ItemStack original = new ItemStack(Items.DIAMOND);
        var removed = new com.rieno.gadgetsandgizmos.lib.blockentity.RemovableBlockLayers.RemovedLayer(original, List.of(original, ItemStack.EMPTY));
        original.setCount(12);
        check(removed.component().getCount() == 1 && removed.contents().size() == 1, "Removed-layer snapshots own their component and contents");
        removed.component().setCount(20);
        removed.contents().getFirst().setCount(30);
        check(removed.component().getCount() == 1 && removed.contents().getFirst().getCount() == 1, "Drop consumers cannot mutate retained removal data");
    }

    private static void requirements(){
        var aliases = new com.rieno.gadgetsandgizmos.lib.config.LinkedBooleanSettings();
        check(!aliases.resolve(true, false, false), "Requirements default off");
        check(aliases.resolve(true, true, false), "Common requirement enables feature");
        check(!aliases.resolve(true, true, false), "Disabling feature disables common requirement");
        check(aliases.resolve(true, false, true), "Enabling feature enables requirement");
        check(!aliases.resolve(true, false, true), "Disabling requirement disables feature");
        check(aliases.resolve(true, true, true), "Both enabled aliases remain enabled");
        check(!aliases.resolve(false, true, true), "Disabled parent forces both aliases off");
        check(!aliases.resolve(true, false, false), "Re-enabling parent leaves requirements optional");
        aliases.reset();
        check(aliases.resolve(true, false, true), "First load retains enabled feature alias");
        aliases.reset();
        check(aliases.resolve(true, true, false), "First load retains enabled requirement alias");
        var cpu = com.rieno.gadgetsandgizmos.lib.control.ComputeUpgradeItem.Kind.CPU;
        var ram = com.rieno.gadgetsandgizmos.lib.control.ComputeUpgradeItem.Kind.RAM;
        check(com.rieno.gadgetsandgizmos.lib.control.ComputeResources.missingHardware(List.of(), false, false).isEmpty(), "Optional hardware allows empty modules");
        check(com.rieno.gadgetsandgizmos.lib.control.ComputeResources.missingHardware(List.of(), true, true).equals(List.of(cpu, ram)), "Missing CPU and RAM are reported separately");
        var hardware = List.of(new com.rieno.gadgetsandgizmos.lib.control.ComputeResources.Hardware(cpu, 1, 0));
        check(com.rieno.gadgetsandgizmos.lib.control.ComputeResources.missingHardware(hardware, true, true).equals(List.of(ram)), "CPU does not satisfy RAM requirement");
        hardware = List.of(new com.rieno.gadgetsandgizmos.lib.control.ComputeResources.Hardware(cpu, 3, 0),
                new com.rieno.gadgetsandgizmos.lib.control.ComputeResources.Hardware(ram, 1, 1024));
        check(com.rieno.gadgetsandgizmos.lib.control.ComputeResources.missingHardware(hardware, true, true).isEmpty(), "Mixed installed tiers satisfy presence requirements");
    }

    private static void check(boolean condition,String message){assertions++;if(!condition)throw new AssertionError(message);}
}
