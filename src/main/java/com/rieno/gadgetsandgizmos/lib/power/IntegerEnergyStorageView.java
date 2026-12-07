package com.rieno.gadgetsandgizmos.lib.power;

import net.neoforged.neoforge.energy.IEnergyStorage;

// Expose exact shared storage through NeoForge's bounded integer capability.
public record IntegerEnergyStorageView(LongEnergyStorage storage) implements IEnergyStorage{
    private static int bounded(long value){ return (int)Math.clamp(value,0,Integer.MAX_VALUE); }
    @Override public int receiveEnergy(int amount, boolean simulate){ return bounded(storage.receiveEnergy(Math.max(0,amount),simulate)); }
    @Override public int extractEnergy(int amount, boolean simulate){ return bounded(storage.extractEnergy(Math.max(0,amount),simulate)); }
    @Override public int getEnergyStored(){ return bounded(storage.getEnergyStored()); }
    @Override public int getMaxEnergyStored(){ return bounded(storage.getMaxEnergyStored()); }
    @Override public boolean canExtract(){ return storage.canExtract(); }
    @Override public boolean canReceive(){ return storage.canReceive(); }
}
