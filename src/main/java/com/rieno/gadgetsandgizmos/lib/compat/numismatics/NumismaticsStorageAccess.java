package com.rieno.gadgetsandgizmos.lib.compat.numismatics;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;

import static com.rieno.gadgetsandgizmos.lib.compat.numismatics.NumismaticsDataAdapter.*;

// Supply shop buffers through normal storage capabilities while reserving extraction for paid purchases
public final class NumismaticsStorageAccess{
    private NumismaticsStorageAccess(){}

    private static Object state(BlockEntity target){
        if(target == null || target.isRemoved() || target.getLevel() == null
                || !target.getLevel().isLoaded(target.getBlockPos())) return null;
        return call(target, "getSalepointState");
    }
    private static Object buffer(BlockEntity target){ return call(state(target), "getBuffer"); }
    private static boolean type(BlockEntity target, String type){
        Object id = call(call(state(target), "getType"), "getId");
        return id instanceof String value && type.equalsIgnoreCase(value);
    }

    public static IItemHandler items(BlockEntity target){
        if(!(buffer(target) instanceof IItemHandler)) return null;
        return new IItemHandler(){
            private IItemHandler storage(){ return buffer(target) instanceof IItemHandler storage ? storage : null; }
            @Override public int getSlots(){ var storage = storage(); return storage == null ? 0 : storage.getSlots(); }
            @Override public ItemStack getStackInSlot(int slot){ var storage = storage(); return storage == null ? ItemStack.EMPTY : storage.getStackInSlot(slot).copy(); }
            @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate){
                var storage = storage();
                return storage == null || target.getLevel().isClientSide ? stack : storage.insertItem(slot, stack, simulate);
            }
            @Override public ItemStack extractItem(int slot, int amount, boolean simulate){ return ItemStack.EMPTY; }
            @Override public int getSlotLimit(int slot){ var storage = storage(); return storage == null ? 0 : storage.getSlotLimit(slot); }
            @Override public boolean isItemValid(int slot, ItemStack stack){ var storage = storage(); return storage != null && storage.isItemValid(slot, stack); }
        };
    }

    public static IFluidHandler fluids(BlockEntity target){
        if(!(buffer(target) instanceof IFluidHandler)) return null;
        return new IFluidHandler(){
            private IFluidHandler storage(){ return buffer(target) instanceof IFluidHandler storage ? storage : null; }
            @Override public int getTanks(){ var storage = storage(); return storage == null ? 0 : storage.getTanks(); }
            @Override public FluidStack getFluidInTank(int tank){ var storage = storage(); return storage == null ? FluidStack.EMPTY : storage.getFluidInTank(tank).copy(); }
            @Override public int getTankCapacity(int tank){ var storage = storage(); return storage == null ? 0 : storage.getTankCapacity(tank); }
            @Override public boolean isFluidValid(int tank, FluidStack stack){ var storage = storage(); return storage != null && storage.isFluidValid(tank, stack); }
            @Override public int fill(FluidStack stack, FluidAction action){
                var storage = storage();
                return storage == null || target.getLevel().isClientSide ? 0 : storage.fill(stack, action);
            }
            @Override public FluidStack drain(FluidStack stack, FluidAction action){ return FluidStack.EMPTY; }
            @Override public FluidStack drain(int amount, FluidAction action){ return FluidStack.EMPTY; }
        };
    }

    public static IEnergyStorage energy(BlockEntity target){
        if(!type(target, "energy")) return null;
        return new IEnergyStorage(){
            @Override public int receiveEnergy(int amount, boolean simulate){
                if(amount <= 0 || !type(target, "energy") || target.getLevel().isClientSide) return 0;
                Object buffer = buffer(target);
                if(buffer instanceof IEnergyStorage storage) return storage.receiveEnergy(amount, simulate);
                Object sample = call(call(state(target), "getFilter"), "copy");
                call(sample, "setAmount", (long)amount);
                return (int)number(call(buffer, "copyToBuffer", sample, simulate));
            }
            @Override public int extractEnergy(int amount, boolean simulate){ return 0; }
            @Override public int getEnergyStored(){ return (int)Math.min(Integer.MAX_VALUE, buffered(state(target), target)); }
            @Override public int getMaxEnergyStored(){
                return (int)Math.min(Integer.MAX_VALUE, number(call(field(state(target), "buffer"), "getCapacity")));
            }
            @Override public boolean canExtract(){ return false; }
            @Override public boolean canReceive(){ return type(target, "energy"); }
        };
    }
}
