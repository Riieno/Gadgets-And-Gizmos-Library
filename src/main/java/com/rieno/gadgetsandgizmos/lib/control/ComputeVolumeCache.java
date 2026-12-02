package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.server.MinecraftServer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

// Share physical media descriptions until inventory events or live fallback slot checks report a delta
public final class ComputeVolumeCache{
    private record Member(UpgradeModule module, long revision, boolean enabled){}
    private record Slot(Object inventory, int index, Object item, Object data, Object name, int count, boolean enabled){}
    private MinecraftServer server;
    private List<Member> members = List.of();
    private List<Slot> slots = List.of();
    private List<ComputeResources.Volume> volumes;

    public List<ComputeResources.Volume> get(MinecraftServer server, Supplier<List<UpgradeModule>> connected) throws IOException{
        var modules = connected.get();
        var nextMembers = new ArrayList<Member>(modules.size());
        boolean tracked = true;
        for(var module : modules){
            long revision = module.inventoryRevision();
            tracked &= revision != Long.MIN_VALUE;
            nextMembers.add(new Member(module, revision, module.enabled()));
        }
        boolean same = this.server == server && members.equals(nextMembers);
        if(volumes != null && same && tracked){
            boolean enabled = true;
            for(var slot : slots){
                if(slot.item() instanceof ComputeUpgradeItem item && item.enabled() != slot.enabled()){ enabled = false; break; }
            }
            if(enabled) return volumes;
        }
        var nextSlots = new ArrayList<Slot>();
        for(var module : modules) for(var inventory : module.inventories()) for(int idx = 0; idx < inventory.getSlots(); idx++){
            ItemStack stack = inventory.getStackInSlot(idx);
            nextSlots.add(new Slot(inventory, idx, stack.getItem(), stack.get(DataComponents.CUSTOM_DATA), stack.get(DataComponents.CUSTOM_NAME),
                    stack.getCount(), stack.getItem() instanceof ComputeUpgradeItem item && item.enabled()));
        }
        if(volumes != null && same && slots.equals(nextSlots)) return volumes;
        var next = ComputeResources.volumes(server, connected);
        this.server = server;
        members = List.copyOf(nextMembers);
        // Opening new media can assign its identity to the item, so publish that post-open state
        nextSlots.clear();
        for(var module : modules) for(var inventory : module.inventories()) for(int idx = 0; idx < inventory.getSlots(); idx++){
            var stack = inventory.getStackInSlot(idx);
            nextSlots.add(new Slot(inventory, idx, stack.getItem(), stack.get(DataComponents.CUSTOM_DATA), stack.get(DataComponents.CUSTOM_NAME),
                    stack.getCount(), stack.getItem() instanceof ComputeUpgradeItem item && item.enabled()));
        }
        slots = List.copyOf(nextSlots);
        volumes = next;
        return volumes;
    }

    public void invalidate(){ server = null; members = List.of(); slots = List.of(); volumes = null; }
}
