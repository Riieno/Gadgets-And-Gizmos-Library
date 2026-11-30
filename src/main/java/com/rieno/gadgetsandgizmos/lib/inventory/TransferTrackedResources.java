package com.rieno.gadgetsandgizmos.lib.inventory;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.function.LongSupplier;
import java.util.function.Supplier;

// Measure executed transfers through adapted physical storage while retaining stable handler identities
public final class TransferTrackedResources implements LocalResourceStorage, TransferTrackedStorage{
    private final Supplier<ResourceRouting.Pool> source;
    private final TransferMeter meter;
    private ResourceRouting.Pool previous;
    private ResourceRouting.Pool tracked = ResourceRouting.Pool.EMPTY;

    public TransferTrackedResources(Supplier<ResourceRouting.Pool> source, LongSupplier clock){
        this.source = java.util.Objects.requireNonNull(source);
        meter = new TransferMeter(clock);
    }

    @Override public ResourceRouting.Pool localResources(){
        var pool = source.get();
        if(pool.equals(previous)) return tracked;
        previous = pool;
        tracked = new ResourceRouting.Pool(
                pool.items().stream().<IItemHandler>map(Items::new).toList(),
                pool.fluids().stream().<IFluidHandler>map(Fluids::new).toList(),
                pool.energy().stream().<IEnergyStorage>map(Energy::new).toList());
        return tracked;
    }

    @Override public TransferMeter.Rates transferRates(){ return meter.rates(); }

    private final class Items implements IItemHandler{
        private final IItemHandler storage;
        private Items(IItemHandler storage){ this.storage = storage; }
        @Override public int getSlots(){ return storage.getSlots(); }
        @Override public ItemStack getStackInSlot(int slot){ return storage.getStackInSlot(slot); }
        @Override public int getSlotLimit(int slot){ return storage.getSlotLimit(slot); }
        @Override public boolean isItemValid(int slot, ItemStack stack){ return storage.isItemValid(slot, stack); }
        @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate){
            int offered = stack.getCount();
            var rest = storage.insertItem(slot, stack, simulate);
            if(!simulate) meter.record(offered - rest.getCount(), 0);
            return rest;
        }
        @Override public ItemStack extractItem(int slot, int amount, boolean simulate){
            var stack = storage.extractItem(slot, amount, simulate);
            if(!simulate) meter.record(0, stack.getCount());
            return stack;
        }
    }

    private final class Fluids implements IFluidHandler, SharedFluidCapacity{
        private final IFluidHandler storage;
        private Fluids(IFluidHandler storage){ this.storage = storage; }
        @Override public long sharedCapacity(){ return SharedFluidCapacity.capacity(storage); }
        @Override public int getTanks(){ return storage.getTanks(); }
        @Override public FluidStack getFluidInTank(int tank){ return storage.getFluidInTank(tank); }
        @Override public int getTankCapacity(int tank){ return storage.getTankCapacity(tank); }
        @Override public boolean isFluidValid(int tank, FluidStack stack){ return storage.isFluidValid(tank, stack); }
        @Override public int fill(FluidStack stack, FluidAction action){
            int amount = storage.fill(stack, action);
            if(action.execute()) meter.record(amount, 0);
            return amount;
        }
        @Override public FluidStack drain(FluidStack stack, FluidAction action){
            var drained = storage.drain(stack, action);
            if(action.execute()) meter.record(0, drained.getAmount());
            return drained;
        }
        @Override public FluidStack drain(int amount, FluidAction action){
            var drained = storage.drain(amount, action);
            if(action.execute()) meter.record(0, drained.getAmount());
            return drained;
        }
    }

    private final class Energy implements IEnergyStorage{
        private final IEnergyStorage storage;
        private Energy(IEnergyStorage storage){ this.storage = storage; }
        @Override public int getEnergyStored(){ return storage.getEnergyStored(); }
        @Override public int getMaxEnergyStored(){ return storage.getMaxEnergyStored(); }
        @Override public boolean canExtract(){ return storage.canExtract(); }
        @Override public boolean canReceive(){ return storage.canReceive(); }
        @Override public int receiveEnergy(int amount, boolean simulate){
            int received = storage.receiveEnergy(amount, simulate);
            if(!simulate) meter.record(received, 0);
            return received;
        }
        @Override public int extractEnergy(int amount, boolean simulate){
            int extracted = storage.extractEnergy(amount, simulate);
            if(!simulate) meter.record(0, extracted);
            return extracted;
        }
    }
}
