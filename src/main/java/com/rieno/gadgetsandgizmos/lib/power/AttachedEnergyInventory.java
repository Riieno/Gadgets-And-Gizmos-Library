package com.rieno.gadgetsandgizmos.lib.power;

import com.rieno.gadgetsandgizmos.lib.GadgetsNGizmosLibrary;
import com.rieno.gadgetsandgizmos.lib.power.powergrid.PowerGridPortableBattery;
import net.minecraft.world.Containers;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

// Tick charging inventories attached to foreign block entities without replacing their ticker
@EventBusSubscriber(modid = GadgetsNGizmosLibrary.MOD_ID)
public final class AttachedEnergyInventory{
    private static final List<WeakReference<AttachedEnergyInventory>> TRACKED = new ArrayList<>();
    private final BlockEntity owner;
    private final Supplier<IEnergyStorage> storage;
    private final BooleanSupplier active;
    private final EnergyItemInventory inventory;

    public AttachedEnergyInventory(BlockEntity owner, Supplier<IEnergyStorage> storage, BooleanSupplier active){
        this.owner = java.util.Objects.requireNonNull(owner);
        this.storage = java.util.Objects.requireNonNull(storage);
        this.active = java.util.Objects.requireNonNull(active);
        inventory = new EnergyItemInventory(owner::setChanged, PowerGridPortableBattery::storage);
        if(owner.getLevel() == null || !owner.getLevel().isClientSide) synchronized(TRACKED){
            TRACKED.removeIf(ref -> ref.get() == null);
            TRACKED.add(new WeakReference<>(this));
        }
    }

    public EnergyItemInventory inventory(){ return inventory; }

    // Return items before an attachment is removed or its physical owner is destroyed
    public void drop(){
        var level = owner.getLevel();
        if(level == null || level.isClientSide) return;
        for(int slot = 0; slot < inventory.getSlots(); slot++){
            var stack = inventory.extractItem(slot, Integer.MAX_VALUE, false);
            if(!stack.isEmpty()) Containers.dropItemStack(level, owner.getBlockPos().getX() + .5,
                    owner.getBlockPos().getY() + .5, owner.getBlockPos().getZ() + .5, stack);
        }
    }

    // Keep discharge and charge rows separate when a multiblock promotes another controller
    public void mergeInto(EnergyItemInventory target){
        if(target == inventory) return;
        for(int slot = 0; slot < inventory.getSlots(); slot++){
            var stack = inventory.getStackInSlot(slot);
            if(stack.isEmpty()) continue;
            for(int dest = slot < 9 ? 0 : 9; dest < (slot < 9 ? 9 : 18); dest++){
                var rest = target.insertItem(dest, stack, false);
                if(rest.getCount() == stack.getCount()) continue;
                inventory.setStackInSlot(slot, rest);
                stack = rest;
                if(stack.isEmpty()) break;
            }
        }
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event){
        List<AttachedEnergyInventory> current = new ArrayList<>();
        synchronized(TRACKED){
            TRACKED.removeIf(ref -> ref.get() == null);
            for(var ref : TRACKED){
                var attached = ref.get();
                if(attached != null) current.add(attached);
            }
        }
        for(var attached : current){
            var level = attached.owner.getLevel();
            if(level == null || level.isClientSide || level.getServer() != event.getServer()
                    || attached.owner.isRemoved() || !com.rieno.gadgetsandgizmos.lib.worker.WorkerContainerAccess.isLoaded(level, attached.owner.getBlockPos())
                    || !attached.active.getAsBoolean()) continue;
            var storage = attached.storage.get();
            if(storage != null) attached.inventory.tick(storage);
        }
    }

    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
    public static void drops(BlockDropsEvent event){
        drop(event.getBlockEntity());
    }

    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
    public static void creativeBreak(BlockEvent.BreakEvent event){
        if(!event.getPlayer().isCreative()) return;
        drop(event.getLevel().getBlockEntity(event.getPos()));
    }

    private static void drop(BlockEntity owner){
        if(owner == null) return;
        List<AttachedEnergyInventory> current = new ArrayList<>();
        synchronized(TRACKED){
            for(var ref : TRACKED){
                var attached = ref.get();
                if(attached != null && attached.owner == owner) current.add(attached);
            }
        }
        for(var attached : current) if(attached.active.getAsBoolean()) attached.drop();
    }
}
