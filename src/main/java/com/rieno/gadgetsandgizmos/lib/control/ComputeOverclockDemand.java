package com.rieno.gadgetsandgizmos.lib.control;

import java.util.List;

// Scale overclock maintenance by installed upgrades and heat by physical CPU upgrades
public final class ComputeOverclockDemand{
    // One configured unit of base heat represents 4096 microseconds of executed reference work
    public static final long REFERENCE_HEAT_NANOS = 4 * ComputeBudget.BASELINE_CPU_NANOS;
    private ComputeOverclockDemand(){}
    public record Settings(double fePerUpgrade, double heatPerCpu, double tier2Multiplier, double tier3Multiplier,
                           double tier2HeatMultiplier, double tier3HeatMultiplier){
        public static final Settings DEFAULT = new Settings(1, 1, 1.1, 1.15);
        public Settings(double fePerUpgrade, double heatPerCpu, double tier2Multiplier, double tier3Multiplier){
            this(fePerUpgrade, heatPerCpu, tier2Multiplier, tier3Multiplier, 1.025, 1.05);
        }
        public Settings(double fePerUpgrade, double heatPerCpu, double tier2Multiplier){
            this(fePerUpgrade, heatPerCpu, tier2Multiplier, 1.15);
        }
        public Settings{
            if(!Double.isFinite(fePerUpgrade) || fePerUpgrade < 0 || !Double.isFinite(heatPerCpu) || heatPerCpu < 0
                    || !Double.isFinite(tier2Multiplier) || tier2Multiplier < 1
                    || !Double.isFinite(tier3Multiplier) || tier3Multiplier < 1
                    || !Double.isFinite(tier2HeatMultiplier) || tier2HeatMultiplier < 1
                    || !Double.isFinite(tier3HeatMultiplier) || tier3HeatMultiplier < 1) throw new IllegalArgumentException("Invalid overclock upgrade demand");
        }
    }
    public record Profile(double upgrades, double cpus, double cpuEfficiency, double cpuHeatEfficiency, double heatCpus){
        public Profile(double upgrades, double cpus, double cpuEfficiency){ this(upgrades, cpus, cpuEfficiency, cpuEfficiency, cpus); }
        public Profile{
            if(!Double.isFinite(upgrades) || upgrades < 0 || !Double.isFinite(cpus) || cpus < 0
                    || !Double.isFinite(cpuEfficiency) || cpuEfficiency <= 0
                    || !Double.isFinite(cpuHeatEfficiency) || cpuHeatEfficiency <= 0
                    || !Double.isFinite(heatCpus) || heatCpus < 0) throw new IllegalArgumentException("Invalid hardware demand profile");
        }
    }

    // Count each installed slot once; extra cores do not become extra physical CPU upgrades
    public static Profile profile(List<ComputeResources.Hardware> hardware, Settings settings){
        double upgrades = 0, cpus = 0, work = 0, weightedWork = 0, weightedHeat = 0, heatCpus = 0;
        for(var item : hardware){
            if(item.kind() == ComputeUpgradeItem.Kind.MINIDISK) continue;
            double factor = item.tier() == 2 ? settings.tier2Multiplier() : item.tier() == 3 ? settings.tier3Multiplier() : 1;
            upgrades += factor;
            if(item.kind() != ComputeUpgradeItem.Kind.CPU) continue;
            cpus += factor;
            double heatFactor = item.tier() == 2 ? settings.tier2HeatMultiplier() : item.tier() == 3 ? settings.tier3HeatMultiplier() : 1;
            heatCpus += heatFactor;
            double capacity = Math.max(0, item.capacity()) * (double)Math.max(1, item.cores());
            work += capacity; weightedWork += capacity * factor; weightedHeat += capacity * heatFactor;
        }
        return new Profile(upgrades, cpus, work > 0 ? weightedWork / work : 1, work > 0 ? weightedHeat / work : 1, heatCpus);
    }

    public static int energyCost(long loadNanos, double temperature, ComputeOverclocking.Settings operating,
                                 int feAtSeething, double seethingTemperature, Profile profile, Settings settings){
        int usage = ComputeThermalState.energyCost(loadNanos, operating.fePerQuantum(), operating.quantumMicros());
        int thermal = ComputeThermalState.temperatureEnergyCost(temperature, feAtSeething, seethingTemperature);
        // Temperature is a cluster cost; installed upgrades only scale their small idle maintenance
        double maintenance = operating.fePerQuantum() * profile.upgrades() * settings.fePerUpgrade();
        double total = Math.ceil(Math.nextDown(usage * profile.cpuEfficiency() + maintenance)) + thermal;
        return total <= 0 ? 0 : (int)Math.min(Integer.MAX_VALUE, Math.ceil(Math.nextDown(total)));
    }

    // Normalize CPU energy to one reference processor at full cluster use, rather than charging every installed MHz
    public static int energyCost(long loadNanos, long cpuCapacityNanos, double temperature, ComputeOverclocking.Settings operating,
                                 int feAtSeething, double seethingTemperature, Profile profile, Settings settings){
        long referenceLoad = cpuCapacityNanos <= 0 ? 0 : (long)Math.min(SimulatedComputeProfiler.MAX_LOAD,
                Math.max(0, loadNanos) / (double)cpuCapacityNanos * ComputeBudget.BASELINE_CPU_NANOS);
        return energyCost(referenceLoad, temperature, operating, feAtSeething, seethingTemperature, profile, settings);
    }

    // Simulated reference work establishes base heat; utilization only amplifies it as the cluster fills
    public static double heat(long simulatedLoadNanos, long cpuCapacityNanos, int hosts, double referenceHeat, double exponent,
                              Profile profile, Settings settings){
        if(hosts < 1 || !Double.isFinite(referenceHeat) || referenceHeat < 0
                || !Double.isFinite(exponent) || exponent < 0 || exponent > 10) throw new IllegalArgumentException("Invalid simulated heat settings");
        if(simulatedLoadNanos <= 0 || cpuCapacityNanos <= 0 || profile.cpus() == 0 || settings.heatPerCpu() == 0) return 0;
        double utilization = Math.clamp(simulatedLoadNanos / (double)cpuCapacityNanos, 0, 1.5);
        double amplification = exponent == 0 ? 1 : 1 + Math.min(3, Math.expm1(exponent * utilization) / Math.expm1(exponent));
        double work = Math.min(simulatedLoadNanos / (double)REFERENCE_HEAT_NANOS * profile.cpuHeatEfficiency(),
                profile.heatCpus() * Math.max(1, utilization));
        return referenceHeat * work * amplification * settings.heatPerCpu() / hosts;
    }

    // Retain the original ratio-based API for integrations; cluster simulation uses simulated reference work
    @Deprecated
    public static double heat(double cpuLoadRatio, int hosts, double fullLoadHeat, double exponent, Profile profile, Settings settings){
        if(hosts < 1) throw new IllegalArgumentException("A cluster needs at least one physical host");
        if(profile.cpus() == 0 || settings.heatPerCpu() == 0) return 0;
        return ComputeThermalState.heatForCpuLoad(cpuLoadRatio, fullLoadHeat, exponent) * profile.heatCpus() * settings.heatPerCpu() / hosts;
    }
}
