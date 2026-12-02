package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.FluidTags;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;

// Own persistent energy, coolant and thermal state independently of the hosting block
public final class ComputeThermalState{
    public static final double AMBIENT = 20;
    public static final double SHUTDOWN = 103;
    public static final double RESTART = 85;

    // Keep CPU heat independent of steam output; hosts may configure its own warm-up temperatures
    public static double cpuHeatMultiplier(double temperature, double warmup, double sustained){
        return cpuHeatMultiplier(temperature, warmup, sustained, 40, 75);
    }
    public static double cpuHeatMultiplier(double temperature, double warmup, double sustained, double start, double end){
        if(!Double.isFinite(temperature) || !Double.isFinite(warmup) || warmup < 0
                || !Double.isFinite(sustained) || sustained < 0 || !Double.isFinite(start)
                || !Double.isFinite(end) || end <= start) throw new IllegalArgumentException("Invalid CPU heat multipliers");
        return warmup + (sustained - warmup) * Math.clamp((temperature - start) / (end - start), 0, 1);
    }
    private double temperature = AMBIENT;
    private boolean shutdown, overclocked;
    private int energyPerTick;
    private final EnergyStorage energy = new EnergyStorage(2_000_000, 2_000_000, 2_000_000);
    private final FluidTank coolant = new FluidTank(4000, stack -> stack.is(FluidTags.WATER));
    private final FluidTank coolantOutlet = new FluidTank(4000, stack -> stack.is(FluidTags.WATER));

    private final net.neoforged.neoforge.energy.IEnergyStorage input = new net.neoforged.neoforge.energy.IEnergyStorage(){
        @Override public int receiveEnergy(int amount, boolean simulate){ return shutdown ? 0 : energy.receiveEnergy(amount, simulate); }
        @Override public int extractEnergy(int amount, boolean simulate){ return 0; }
        @Override public int getEnergyStored(){ return energy.getEnergyStored(); }
        @Override public int getMaxEnergyStored(){ return energy.getMaxEnergyStored(); }
        @Override public boolean canExtract(){ return false; }
        @Override public boolean canReceive(){ return !shutdown; }
    };
    public EnergyStorage energy(){ return energy; }
    // External networks may fill the OC buffer only while the module is available
    public net.neoforged.neoforge.energy.IEnergyStorage energyInput(){ return input; }
    public FluidTank coolant(){ return coolant; }
    public FluidTank coolantOutlet(){ return coolantOutlet; }
    public int coolantStored(){ return coolant.getFluidAmount() + coolantOutlet.getFluidAmount(); }

    // Credit fresh water once and retain used water for optional extraction; excess keeps the input-only disposal path
    public int processCoolant(){
        var processed = coolant.drain(Integer.MAX_VALUE, net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
        if(processed.isEmpty()) return 0;
        coolantOutlet.fill(processed, net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
        return processed.getAmount();
    }
    public double temperature(){ return temperature; }
    public boolean shutdown(){ return shutdown; }
    public boolean overclocked(){ return overclocked && !shutdown; }
    public int energyPerTick(){ return shutdown ? 0 : energyPerTick; }

    // Cooling continues during shutdown; resumption requires a clear margin below the trip point
    public void tick(boolean powered, double heat, double cooling, int fe){ tick(powered, heat, cooling, fe, 1); }

    // Connected thermal mass slows both heating and cooling while preserving the energy balance
    public void tick(boolean powered, double heat, double cooling, int fe, double thermalMass){
        if(!Double.isFinite(thermalMass) || thermalMass < 1) throw new IllegalArgumentException("Thermal mass must be finite and at least one");
        double next = temperature + (Math.max(0, heat) - Math.max(0, cooling)) / thermalMass;
        // The CPU stops at the trip point, preventing exponential loads from overshooting into an unrecoverable hot state
        if(powered && temperature < SHUTDOWN) next = Math.min(SHUTDOWN, next);
        temperature = Math.max(AMBIENT, Math.min(1000, next));
        if(temperature >= SHUTDOWN) shutdown = true;
        else if(temperature <= RESTART) shutdown = false;
        overclocked = powered && !shutdown;
        energyPerTick = overclocked ? Math.max(0, fe) : 0;
    }

    // Share a connected cluster's hottest state so adding cold modules cannot bypass a trip
    public void synchronize(double temperature, boolean shutdown){
        this.temperature = Math.max(AMBIENT, Math.min(1000, Double.isFinite(temperature) ? temperature : AMBIENT));
        this.shutdown = shutdown;
        if(shutdown){ overclocked = false; energyPerTick = 0; }
    }

    public CompoundTag save(net.minecraft.core.HolderLookup.Provider registries){
        var tag = new CompoundTag();
        tag.putInt("Energy", energy.getEnergyStored()); tag.put("Coolant", coolant.writeToNBT(registries, new CompoundTag()));
        tag.put("CoolantOutlet", coolantOutlet.writeToNBT(registries, new CompoundTag()));
        tag.putDouble("Temperature", temperature); tag.putBoolean("Shutdown", shutdown);
        tag.putBoolean("Overclocked", overclocked); tag.putInt("EnergyPerTick", energyPerTick);
        return tag;
    }
    public void load(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries){
        energy.extractEnergy(Integer.MAX_VALUE, false); energy.receiveEnergy(Math.max(0, tag.getInt("Energy")), false);
        coolant.readFromNBT(registries, tag.getCompound("Coolant"));
        coolantOutlet.readFromNBT(registries, tag.getCompound("CoolantOutlet"));
        synchronize(tag.contains("Temperature") ? tag.getDouble("Temperature") : AMBIENT, tag.getBoolean("Shutdown"));
        overclocked = tag.getBoolean("Overclocked") && !shutdown; energyPerTick = overclocked ? Math.max(0, tag.getInt("EnergyPerTick")) : 0;
    }

    // Normalize the exponential curve at full installed CPU load; RAM and SSD are not heat inputs
    public static double heatForCpuLoad(double loadRatio, double fullLoadHeat, double exponent){
        if(!Double.isFinite(loadRatio) || !Double.isFinite(fullLoadHeat) || fullLoadHeat < 0
                || !Double.isFinite(exponent) || exponent < 0 || exponent > 10) throw new IllegalArgumentException("Invalid CPU heat curve");
        double load = Math.clamp(loadRatio, 0, 4);
        double scale = exponent == 0 ? load : Math.expm1(exponent * load) / Math.expm1(exponent);
        return fullLoadHeat * Math.max(.05, scale);
    }

    // Temperature overhead is charged once per powered cluster in addition to CPU load
    public static int temperatureEnergyCost(double temperature, int feAtSeething, double seethingTemperature){
        if(feAtSeething < 0 || !Double.isFinite(seethingTemperature) || seethingTemperature <= AMBIENT)
            throw new IllegalArgumentException("Invalid temperature energy settings");
        if(!Double.isFinite(temperature) || temperature <= AMBIENT || feAtSeething == 0) return 0;
        return (int)Math.min(Integer.MAX_VALUE, Math.ceil(feAtSeething * ((temperature - AMBIENT) / (seethingTemperature - AMBIENT))));
    }
    public static int energyCost(long loadNanos, int energyPerQuantum, double quantumMicros,
                                 double temperature, int feAtSeething, double seethingTemperature){
        return (int)Math.min(Integer.MAX_VALUE, (long)energyCost(loadNanos, energyPerQuantum, quantumMicros)
                + temperatureEnergyCost(temperature, feAtSeething, seethingTemperature));
    }

    public static int energyCost(long loadNanos, int energyPerQuantum, double quantumMicros){
        if(loadNanos <= 0 || energyPerQuantum <= 0) return 0;
        if(!Double.isFinite(quantumMicros) || quantumMicros <= 0) throw new IllegalArgumentException("CPU load quantum must be positive");
        return (int)Math.min(Integer.MAX_VALUE, Math.ceil(loadNanos / (quantumMicros * 1000)) * energyPerQuantum);
    }
}
