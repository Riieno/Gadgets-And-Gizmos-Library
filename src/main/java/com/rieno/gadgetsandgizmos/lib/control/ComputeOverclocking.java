package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

// Charge each physical cluster once and publish its operating state to all compute consumers
public final class ComputeOverclocking{
    private static final Set<Source> SOURCES = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<Source, Boolean> ENABLED = new WeakHashMap<>();
    private static final Map<Source, BoilerSignal> BOILER_SIGNALS = new WeakHashMap<>();
    private record BoilerSignal(ComputeCooling.BoilerSettings settings, double value){}
    private static boolean installed;
    private ComputeOverclocking(){}

    public interface Source extends UpgradeModule{
        ComputeThermalState thermalState();
        Settings overclockSettings();
        default ComputeCooling.Settings coolingSettings(){ return ComputeCooling.Settings.DEFAULT; }
        default ComputeCooling.BoilerSettings boilerSettings(){ return ComputeCooling.BoilerSettings.DEFAULT; }
        default ComputeCooling.BoilerSettings boilerCoolingSettings(){ return ComputeCooling.BoilerSettings.TRANSFER_REFERENCE; }
        default int temperatureFeAtSeething(){ return 9500; }
        default double temperatureFeReference(){ return 90; }
        default double heatExponent(){ return 3; }
        default ComputeOverclockDemand.Settings demandSettings(){ return ComputeOverclockDemand.Settings.DEFAULT; }
        default ComputeCooling.TransferSettings transferSettings(){ return ComputeCooling.TransferSettings.DEFAULT; }
        default ComputePowerDemand.Settings powerSettings(){ return ComputePowerDemand.Settings.DISABLED; }
        default int loadFeAtLimit(){ return 0; }
        default void powerDemand(List<? extends Source> modules, int energyPerTick){}
        default void synchronizePower(){}
        void thermalChanged();
        default void overclockTick(boolean active){}
    }
    public record Settings(boolean enabled, int fePerQuantum, double quantumMicros, double multiplier,
                           double heatPerFullLoad, double passiveCooling){
        public Settings{
            if(fePerQuantum < 0 || !Double.isFinite(quantumMicros) || quantumMicros <= 0
                    || !Double.isFinite(multiplier) || multiplier < 1 || !Double.isFinite(heatPerFullLoad)
                    || heatPerFullLoad < 0 || !Double.isFinite(passiveCooling) || passiveCooling < 0)
                throw new IllegalArgumentException("Invalid compute operating settings");
        }
    }

    public static synchronized void track(Source source){
        SOURCES.add(source);
        if(!installed){ installed = true; NeoForge.EVENT_BUS.addListener(ComputeOverclocking::tick); }
    }

    public static ComputeBudget.Resources capacity(Collection<? extends UpgradeModule> modules){
        var total = ComputeBudget.Resources.ZERO;
        for(var module : modules){
            var raw = ComputeBudget.capacity(ComputeResources.hardware(List.of(module)));
            if(module instanceof Source source && source.overclockSettings().enabled()){
                if(source.thermalState().shutdown()) raw = ComputeBudget.Resources.ZERO;
                else if(source.thermalState().overclocked()) raw = boostedCapacity(raw, source.overclockSettings().multiplier());
            }
            total = total.plus(raw);
        }
        return total;
    }
    public static ComputeBudget.Resources boostedCapacity(ComputeBudget.Resources base, double multiplier){
        if(!Double.isFinite(multiplier) || multiplier < 1) throw new IllegalArgumentException("Invalid overclock multiplier");
        return new ComputeBudget.Resources((long)Math.min(Long.MAX_VALUE, Math.floor(base.cpuNanos() * multiplier)),
                (long)Math.min(Long.MAX_VALUE, Math.floor(base.ramBytes() * multiplier)), base.ssdBytes());
    }
    // Devices without CPU requirements keep running independently of connected hardware
    public static boolean cpuAllows(Collection<? extends UpgradeModule> modules, ComputeBudget.Report report, long load){
        if(!report.required().cpu()) return true;
        boolean enabled = modules.stream().anyMatch(module -> module instanceof Source source && source.overclockSettings().enabled());
        return !shutdown(modules) && report.cpuAllows(load) && (!enabled || load <= report.cpuCapacity());
    }

    // Rejected reservations are never converted into synthetic CPU execution or thermal work
    public static long thermalLoad(long executedCpuNanos, long baseCpuNanos, double multiplier){
        if(!Double.isFinite(multiplier) || multiplier < 1) throw new IllegalArgumentException("Invalid overclock multiplier");
        return executedCpuNanos > 0 && baseCpuNanos > 0 && executedCpuNanos <= baseCpuNanos * multiplier ? executedCpuNanos : 0;
    }

    public static boolean shutdown(Collection<? extends UpgradeModule> modules){
        return modules.stream().anyMatch(module -> module instanceof Source source
                && source.overclockSettings().enabled() && source.thermalState().shutdown());
    }
    public static Map<String, Object> telemetry(Collection<? extends UpgradeModule> modules){
        double temperature = ComputeThermalState.AMBIENT; boolean active = false, enabled = false, stopped = false; long energy = 0;
        for(var module : modules) if(module instanceof Source source){
            enabled |= source.overclockSettings().enabled(); active |= source.overclockSettings().enabled() && source.thermalState().overclocked();
            stopped |= source.overclockSettings().enabled() && source.thermalState().shutdown();
            temperature = Math.max(temperature, source.thermalState().temperature()); energy += source.thermalState().energyPerTick();
        }
        return Map.of("enabled", enabled, "overclocked", active, "temperature", temperature,
                "thermal_shutdown", stopped, "energy_per_tick", energy, "tjmax", ComputeThermalState.SHUTDOWN);
    }

    private static synchronized void tick(ServerTickEvent.Pre event){
        Set<BlockEntity> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        for(var source : List.copyOf(SOURCES)){
            if(!(source instanceof BlockEntity entity) || entity.isRemoved() || !(entity.getLevel() instanceof ServerLevel level)
                    || level.getServer() != event.getServer()) continue;
            if(!level.isLoaded(entity.getBlockPos()) || UpgradeModuleConnections.find(level, entity.getBlockPos()) != source) continue;
            boolean enabled = source.overclockSettings().enabled();
            if(!Boolean.valueOf(enabled).equals(ENABLED.put(source, enabled))){
                level.invalidateCapabilities(entity.getBlockPos());
                ComputeCooling.refreshBoiler(level, entity.getBlockPos());
            }
            if(!enabled){
                var state = source.thermalState();
                source.powerDemand(List.of(source), 0);
                source.synchronizePower();
                boolean changed = state.overclocked() || state.temperature() > ComputeThermalState.AMBIENT;
                state.tick(false, 0, ComputeCooling.passiveCooling(state.temperature(), source.overclockSettings().passiveCooling(), source.transferSettings()), 0);
                source.overclockTick(false);
                if(changed) source.thermalChanged();
                continue;
            }
            if(visited.contains(entity)) continue;
            var modules = new ArrayList<Source>();
            for(BlockPos pos : source.multiblock().members()){
                var member = UpgradeModuleConnections.find(level, pos);
                if(member instanceof Source physical && member instanceof BlockEntity block && visited.add(block)) modules.add(physical);
            }
            if(!modules.isEmpty()) step(level, modules);
        }
    }

    // Simulation checks all buffers before extraction, preventing partial payment on an underpowered cluster
    public static void step(ServerLevel level, List<? extends Source> modules){
        if(modules.isEmpty()) return;
        Settings settings = modules.getFirst().overclockSettings();
        var hardware = ComputeResources.hardware(new ArrayList<>(modules));
        var base = ComputeBudget.capacity(hardware);
        var demandSettings = modules.getFirst().demandSettings();
        var demand = ComputeOverclockDemand.profile(hardware, demandSettings);
        long cpu = base.cpuNanos();
        long load = thermalLoad(ComputeResourcePool.usage(level.getServer(), new ArrayList<>(modules)).executedCpuNanos(), cpu, settings.multiplier());
        long stored = modules.stream().mapToLong(module -> module.thermalState().energy().getEnergyStored()).sum();
        double temperature = modules.stream().mapToDouble(module -> module.thermalState().temperature()).max().orElse(20);
        int cost = ComputeOverclockDemand.energyCost(load, cpu, temperature, settings,
                modules.getFirst().temperatureFeAtSeething(), modules.getFirst().temperatureFeReference(), demand, demandSettings);
        cost = ComputePowerDemand.energyCost(cost, hardware, modules.getFirst().powerSettings());
        cost = (int)Math.min(Integer.MAX_VALUE, (long)cost + ComputePowerDemand.loadEnergyCost(load, cpu, settings.multiplier(), modules.getFirst().loadFeAtLimit()));
        boolean stopped = modules.stream().anyMatch(module -> module.thermalState().shutdown());
        if(temperature <= ComputeThermalState.RESTART) stopped = false;
        int requested = settings.enabled() && !stopped && (cpu > 0 || base.ramBytes() > 0) ? cost : 0;
        for(var module : modules) module.powerDemand(modules, requested);
        modules.getFirst().synchronizePower();
        stored = modules.stream().mapToLong(module -> module.thermalState().energy().getEnergyStored()).sum();
        boolean powered = settings.enabled() && (cpu > 0 || base.ramBytes() > 0) && !stopped && stored > 0 && stored >= cost;
        int left = powered ? cost : 0;
        var sample = settings.enabled() ? ComputeCooling.sample(level, modules, temperature) : ComputeCooling.Sample.EMPTY;
        double cooling = ComputeCooling.passiveCooling(temperature, settings.passiveCooling(), modules.getFirst().transferSettings()) + sample.cooling();
        double heat = powered && cpu > 0 ? ComputeOverclockDemand.heat(load, cpu, modules.size(), settings.heatPerFullLoad(),
                modules.getFirst().heatExponent(), demand, demandSettings) : 0;
        for(var module : modules){
            var state = module.thermalState();
            state.synchronize(temperature, stopped);
            int taken = state.energy().extractEnergy(left, false); left -= taken;
            state.tick(powered, heat, cooling, taken, sample.thermalMass());
        }
        double nextTemperature = modules.stream().mapToDouble(module -> module.thermalState().temperature()).average().orElse(20);
        boolean shutdown = modules.stream().anyMatch(module -> module.thermalState().shutdown());
        for(var module : modules){
            module.thermalState().synchronize(nextTemperature, shutdown);
            if(module instanceof BlockEntity block){
                var boiler = module.boilerSettings();
                double signal = ComputeCooling.boilerSignal(module.thermalState().temperature(), boiler);
                var previous = BOILER_SIGNALS.get(module);
                boolean changed = previous == null || !previous.settings().equals(boiler) || Double.compare(previous.value(), signal) != 0;
                if(changed && (previous == null || !previous.settings().equals(boiler) || (int)previous.value() != (int)signal || level.getGameTime() % 10 == 0)){
                    BOILER_SIGNALS.put(module, new BoilerSignal(boiler, signal));
                    ComputeCooling.refreshBoiler(level, block.getBlockPos());
                }
            }
            module.overclockTick(settings.enabled() && module.thermalState().overclocked() && !shutdown);
            module.thermalChanged();
        }
    }
}
