package com.rieno.gadgetsandgizmos.lib.control;

import java.util.List;

// Add physical CPU power once to the shared FE bill, then expose its exact electrical equivalent
public final class ComputePowerDemand{
    private ComputePowerDemand(){}
    public record Settings(double tier1Watts, double tier2Watts, double tier3Watts, double fePerWatt){
        public static final Settings DISABLED = new Settings(0, 0, 0, 10);
        public Settings{
            if(!Double.isFinite(tier1Watts) || tier1Watts < 0 || !Double.isFinite(tier2Watts) || tier2Watts < 0
                    || !Double.isFinite(tier3Watts) || tier3Watts < 0 || !Double.isFinite(fePerWatt) || fePerWatt <= 0)
                throw new IllegalArgumentException("Invalid compute power settings");
        }
    }

    public static double baseWatts(List<ComputeResources.Hardware> hardware, Settings settings){
        double total = 0;
        for(var item : hardware){
            if(item.kind() != ComputeUpgradeItem.Kind.CPU) continue;
            total += item.tier() == 3 ? settings.tier3Watts() : item.tier() == 2 ? settings.tier2Watts() : settings.tier1Watts();
        }
        return total;
    }

    public static int energyCost(int operatingFe, List<ComputeResources.Hardware> hardware, Settings settings){
        return (int)Math.min(Integer.MAX_VALUE, Math.max(0, operatingFe) + Math.ceil(baseWatts(hardware, settings) * settings.fePerWatt()));
    }

    public static double watts(int energyPerTick, Settings settings){ return Math.max(0, energyPerTick) / settings.fePerWatt(); }

    public static int loadEnergyCost(long load, long capacity, double multiplier, int feAtLimit){
        if(!Double.isFinite(multiplier) || multiplier < 1 || feAtLimit < 0) throw new IllegalArgumentException("Invalid load power curve");
        if(load <= 0 || capacity <= 0) return 0;
        double fraction = Math.clamp(load / (capacity * multiplier), 0, 1);
        return (int)Math.ceil(feAtLimit * fraction * fraction);
    }
}
