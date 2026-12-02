package com.rieno.gadgetsandgizmos.lib.power.powergrid;

import com.rieno.gadgetsandgizmos.lib.power.ElectricalConsumer;
import org.patryk3211.powergrid.electricity.base.IElectricEntity;
import org.patryk3211.powergrid.electricity.febridge.IFEBridgeHandler;

// Consume solved electrical power only inside the host's nominal voltage band
final class PowerGridConsumerCircuit{
    private PowerGridLimitedSource source;
    private long settledTick = Long.MIN_VALUE;
    private double demand, fraction;

    void build(IElectricEntity.CircuitBuilder builder){
        builder.setTerminalCount(2);
        source = new PowerGridLimitedSource(builder.terminalNode(0), builder.terminalNode(1));
        builder.add(source);
    }

    double volts(){
        if(source == null || source.getNetwork() == null || !source.isConverged()) return 0;
        double value = source.getPositive().getVoltage() - source.getNegative().getVoltage();
        return Double.isFinite(value) ? value : 0;
    }
    double amps(){
        if(source == null || source.getNetwork() == null || !source.isConverged()) return 0;
        double value = source.getCurrent();
        return Double.isFinite(value) ? value : 0;
    }
    double watts(){ return Math.max(0, volts() * amps()); }

    static boolean acceptsVoltage(double actual, double required){
        return Double.isFinite(actual) && Double.isFinite(required) && required > 0
                && Math.abs(actual) >= required * .95 && Math.abs(actual) <= required * 1.05;
    }

    void settle(ElectricalConsumer host, long tick, boolean connected){
        if(settledTick == tick) return;
        settledTick = tick;
        var input = host.electricalInput();
        double ratio = IFEBridgeHandler.wattToFE();
        if(!connected || host.demandWatts() <= 0 || !input.canReceive() || !acceptsVoltage(volts(), host.requiredVoltage())
                || !Double.isFinite(ratio) || ratio <= 0){ fraction = 0; return; }
        double available = Math.min(demand, watts()) * ratio + fraction;
        int whole = (int)Math.min(Integer.MAX_VALUE, Math.floor(available));
        int accepted = input.receiveEnergy(whole, false);
        fraction = accepted == whole ? available - whole : 0;
    }

    void configure(ElectricalConsumer host, double watts, double safeAmps){
        if(source == null) return;
        demand = Double.isFinite(watts) ? Math.max(0, watts) : 0;
        double voltage = host.requiredVoltage();
        if(demand <= 0 || !host.electricalInput().canReceive() || host.electricalInput().receiveEnergy(1, true) == 0
                || !acceptsVoltage(volts(), voltage)){
            disable(); return;
        }
        double measured = Math.abs(volts());
        source.configure(0, Math.clamp(measured * measured / demand, 1.0E-6, 1.0E12),
                Math.min(safeAmps, demand / (voltage * .95)), true, false);
    }

    void disable(){ if(source != null) source.configure(0, 1.0E12, 0, false, false); }
}
