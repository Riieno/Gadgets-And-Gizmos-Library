package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import com.rieno.gadgetsandgizmos.lib.graph.*;
import java.util.*;

// Exercise the load tariff, thermal latch and graph telemetry independently of world rendering
public final class ComputeOverclockChecks{
    private static int checks;
    public static void main(String[] args){
        net.neoforged.fml.loading.LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        check(ComputeThermalState.energyCost(0, 10, 5) == 0, "Idle CPUs have no load tariff");
        check(ComputeThermalState.energyCost(5000, 10, 5) == 10, "Five microseconds costs ten FE per tick");
        check(ComputeThermalState.energyCost(5001, 10, 5) == 20, "Partial load quanta are charged once");
        check(ComputeThermalState.energyCost(25000, 4, 10) == 12, "Both tariff settings affect energy demand");
        check(ComputeThermalState.energyCost(Long.MAX_VALUE, 1000000, .001) == Integer.MAX_VALUE, "Energy requests cannot overflow");
        check(ComputeThermalState.temperatureEnergyCost(20,9500,90)==0, "Ambient temperature has no surcharge");
        check(ComputeThermalState.temperatureEnergyCost(55,9500,90)==4750, "Half the thermal rise costs half the surcharge");
        check(ComputeThermalState.temperatureEnergyCost(90,9500,90)==9500, "Seething costs 9500 FE per tick beyond CPU usage");
        check(ComputeThermalState.temperatureEnergyCost(100,9500,90)>9500, "Surcharge keeps rising above seething");
        check(ComputeThermalState.temperatureEnergyCost(75,9500,75)==9500, "The configured seething cutoff anchors FE scaling");
        check(ComputeThermalState.temperatureEnergyCost(90,0,90)==0, "Temperature surcharge can be disabled independently");
        check(ComputeThermalState.energyCost(5000,10,5,90,9500,90)==9510, "Temperature and simulated CPU costs are added");
        check(ComputeThermalState.energyCost(0,10,5,90,9500,90)==9500, "Hot idle clusters still pay the maintenance surcharge");
        check(ComputeThermalState.energyCost(Long.MAX_VALUE,1000000,.001,1000,Integer.MAX_VALUE,90)==Integer.MAX_VALUE,
                "Combined CPU and temperature costs saturate without integer overflow");
        var demandSettings = ComputeOverclockDemand.Settings.DEFAULT;
        var op = new ComputeOverclocking.Settings(true,10,5,1.25,.1,.0005);
        var cpu1 = new ComputeResources.Hardware(ComputeUpgradeItem.Kind.CPU,1,500,1);
        var cpu2 = new ComputeResources.Hardware(ComputeUpgradeItem.Kind.CPU,2,1000,2);
        var cpu3 = new ComputeResources.Hardware(ComputeUpgradeItem.Kind.CPU,3,2000,4);
        var ram1 = new ComputeResources.Hardware(ComputeUpgradeItem.Kind.RAM,1,1024);
        var ssd1 = new ComputeResources.Hardware(ComputeUpgradeItem.Kind.SSD,1,1024);
        var disk1 = new ComputeResources.Hardware(ComputeUpgradeItem.Kind.MINIDISK,1,1024);
        var electrical = new ComputePowerDemand.Settings(70,140,240,10);
        check(ComputePowerDemand.baseWatts(List.of(cpu1,cpu2,cpu3,ram1,ssd1,disk1),electrical)==450,
                "Physical CPU tiers draw 70, 140 and 240 watts without billing cores or memory again");
        check(ComputePowerDemand.energyCost(1234,List.of(cpu1,cpu2,cpu3),electrical)==5734,
                "CPU watts convert to the same shared FE tariff");
        check(ComputePowerDemand.watts(5734,electrical)==573.4,"The complete FE bill has an exact watt equivalent");
        check(ComputePowerDemand.energyCost(1234,List.of(cpu1),ComputePowerDemand.Settings.DISABLED)==1234,
                "Existing library consumers retain their FE tariff until opting into CPU wattage");
        check(ComputePowerDemand.loadEnergyCost(1250,1000,1.25,20000)==20000,
                "The default overclock limit adds twenty thousand FE once per cluster");
        check(ComputePowerDemand.loadEnergyCost(625,1000,1.25,20000)==5000,
                "Half the overclock load adds one quarter of the new load tariff");
        check(ComputePowerDemand.loadEnergyCost(0,1000,1.25,20000)==0,
                "Idle and rejected execution generate no added load tariff");
        check(ComputePowerDemand.energyCost(Integer.MAX_VALUE,List.of(cpu3),electrical)==Integer.MAX_VALUE,
                "Electrical billing saturates without integer overflow");
        var oneCpu = ComputeOverclockDemand.profile(List.of(cpu1),demandSettings);
        var twoCpu = ComputeOverclockDemand.profile(List.of(cpu1,cpu1),demandSettings);
        var allHardware = ComputeOverclockDemand.profile(List.of(cpu1,ram1,ssd1,disk1),demandSettings);
        check(oneCpu.upgrades()==1&&oneCpu.cpus()==1&&oneCpu.cpuEfficiency()==1,"One Tier 1 CPU retains the baseline demand");
        check(allHardware.upgrades()==3&&allHardware.cpus()==1,"CPU, RAM and SSD count toward FE; minidisks do not");
        check(ComputeOverclockDemand.energyCost(5000,90,op,9500,90,oneCpu,demandSettings)==9520,"Temperature surcharge is charged once alongside CPU work and small idle upkeep");
        check(ComputeOverclockDemand.energyCost(5000,90,op,9500,90,allHardware,demandSettings)==9540,"RAM and SSD add OC maintenance without rebilling CPU work");
        check(ComputeOverclockDemand.energyCost(5000,90,op,9500,90,twoCpu,demandSettings)==9530,"A second CPU adds maintenance at the same total measured workload");
        check(ComputeOverclockDemand.energyCost(10000,90,op,9500,90,twoCpu,demandSettings)==9540,"Additional CPU work is billed once alongside per-upgrade maintenance");
        check(Math.abs(ComputeOverclockDemand.heat(1,1,.1,3,allHardware,demandSettings)-.1)<1E-12,"RAM and SSD never increase CPU heat");
        check(Math.abs(ComputeOverclockDemand.heat(1,1,.1,3,twoCpu,demandSettings)-.2)<1E-12,"Two physical CPU upgrades produce twice the heat in one host");
        check(Math.abs(ComputeOverclockDemand.heat(1,2,.1,3,twoCpu,demandSettings)-.1)<1E-12,"CPU heat is shared across physical cluster hosts without duplication");
        var tier2 = ComputeOverclockDemand.profile(List.of(cpu2),demandSettings);
        var tier3 = ComputeOverclockDemand.profile(List.of(cpu3),demandSettings);
        check(ComputeOverclockDemand.energyCost(5000,90,op,9500,90,tier2,demandSettings)==9522,"Tier 2 pays the default ten-percent maintenance and CPU-work penalty");
        check(Math.abs(ComputeOverclockDemand.heat(1,1,.1,3,tier2,demandSettings)-.1025)<1E-12,"Tier 2 CPU produces 2.5-percent extra heat");
        check(ComputeOverclockDemand.energyCost(5000,90,op,9500,90,tier3,demandSettings)==9523
                &&Math.abs(ComputeOverclockDemand.heat(1,1,.1,3,tier3,demandSettings)-.105)<1E-12,"Tier 3 pays fifteen-percent additional FE and five-percent additional heat");
        var tier3Memory = ComputeOverclockDemand.profile(List.of(
                new ComputeResources.Hardware(ComputeUpgradeItem.Kind.RAM,3,1024),
                new ComputeResources.Hardware(ComputeUpgradeItem.Kind.SSD,3,1024)),demandSettings);
        check(Math.abs(tier3Memory.upgrades()-2.3)<1E-12&&tier3Memory.cpus()==0,
                "Tier 3 RAM and SSD carry the fifteen-percent maintenance penalty without CPU heat");
        check(ComputeOverclockDemand.energyCost(0,90,op,9500,90,tier3Memory,demandSettings)==9523,
                "Tier 3 RAM and SSD pricing uses the configured maintenance penalty");
        var customTier3 = new ComputeOverclockDemand.Settings(1,1,1.1,1.25);
        var customProfile = ComputeOverclockDemand.profile(List.of(cpu3),customTier3);
        check(ComputeOverclockDemand.energyCost(5000,90,op,9500,90,customProfile,customTier3)==9525
                &&Math.abs(ComputeOverclockDemand.heat(1,1,.1,3,customProfile,customTier3)-.105)<1E-12,
                "Tier 3 demand can be configured independently of Tier 2");
        check(new ComputeOverclockDemand.Settings(1,1,1.1).tier3Multiplier()==1.15,
                "Existing demand constructors use the updated Tier 3 default");
        var mixed = ComputeOverclockDemand.profile(List.of(cpu1,cpu2),demandSettings);
        check(Math.abs(mixed.cpuEfficiency()-1.08)<1E-12,"Mixed CPU tiers weight work efficiency by installed compute capacity");
        var memoryOnly = ComputeOverclockDemand.profile(List.of(ram1,ssd1),demandSettings);
        check(ComputeOverclockDemand.energyCost(0,20,op,9500,90,memoryOnly,demandSettings)==20,"RAM-only powered setups pay idle maintenance per upgrade");
        check(ComputeOverclockDemand.heat(1,1,.1,3,memoryOnly,demandSettings)==0,"Memory and storage hardware have no CPU heat source");
        var higherFe = new ComputeOverclockDemand.Settings(2,1,1.1);
        check(ComputeOverclockDemand.energyCost(5000,90,op,9500,90,allHardware,higherFe)==9570,"FE demand scalar changes maintenance independently of CPU work");
        var higherHeat = new ComputeOverclockDemand.Settings(1,2,1.1);
        check(Math.abs(ComputeOverclockDemand.heat(1,1,.1,3,oneCpu,higherHeat)-.2)<1E-12
                &&ComputeOverclockDemand.energyCost(5000,90,op,9500,90,oneCpu,higherHeat)==9520,"CPU heat scalar does not alter FE billing");
        check(ComputeOverclockDemand.energyCost(5000,90,op,9500,90,allHardware,new ComputeOverclockDemand.Settings(0,1,1.1))==9510,"Zero upgrade scalar disables idle upkeep while retaining the cluster temperature surcharge");
        check(ComputeOverclockDemand.heat(1,1,.1,3,oneCpu,new ComputeOverclockDemand.Settings(1,0,1.1))==0,"CPU heat scalar can disable generated heat");
        check(ComputeOverclockDemand.energyCost(Long.MAX_VALUE,1000,op,Integer.MAX_VALUE,90,allHardware,higherFe)==Integer.MAX_VALUE,"Per-upgrade FE cannot overflow the bill");
        long reference = ComputeBudget.BASELINE_CPU_NANOS;
        double measured = ComputeOverclockDemand.heat(reference,reference,1,.1,3,oneCpu,demandSettings);
        check(Math.abs(measured-.05)<1E-12,"Profiler time establishes base heat before the utilization multiplier");
        check(Math.abs(ComputeOverclockDemand.heat(reference,reference*4,1,.1,0,oneCpu,demandSettings)-.025)<1E-12,
                "At zero amplification the same measured work retains its base heat regardless of CPU capacity");
        check(Math.abs(ComputeOverclockDemand.heat(reference,reference,1,.1,0,twoCpu,demandSettings)-.025)<1E-12,
                "CPU count does not multiply already aggregated profiler work");
        check(Math.abs(2*ComputeOverclockDemand.heat(reference,reference,2,.1,3,twoCpu,demandSettings)-measured)<1E-12,
                "Spreading profiler work across hosts conserves cluster heat at equal utilization");
        check(ComputeOverclockDemand.heat(reference,reference*2,1,.1,3,twoCpu,demandSettings)<measured,
                "Extra installed CPU capacity reduces only the utilization amplification");
        check(Math.abs(ComputeOverclockDemand.heat(reference*2,reference*2,1,.1,3,oneCpu,demandSettings)-2*measured)<1E-12,
                "Twice the profiler work at the same utilization produces twice the heat");
        double halfUtil=ComputeOverclockDemand.heat(reference,reference*2,1,.1,3,oneCpu,demandSettings);
        double quarterUtil=ComputeOverclockDemand.heat(reference,reference*4,1,.1,3,oneCpu,demandSettings);
        check(measured-halfUtil>halfUtil-quarterUtil,"Utilization amplification steepens exponentially independently of profiler time");
        check(ComputeOverclockDemand.heat(0,reference,1,.1,3,oneCpu,demandSettings)==0,
                "No measured profiler work generates no CPU heat");
        check(Math.abs(ComputeOverclockDemand.heat(reference,reference,1,.1,3,allHardware,demandSettings)-measured)<1E-12,
                "RAM and SSD do not alter profiler-driven CPU heat");
        check(Math.abs(ComputeOverclockDemand.heat(reference,reference,1,.1,3,tier3,demandSettings)-measured*1.05)<1E-12,
                "Tier 3 heat inefficiency applies once to measured work");
        var combinedGauge = new ComputeMonitorSnapshot(true,1,List.of(
                new ComputeMonitorSnapshot.Metric(ComputeMonitorSnapshot.Resource.CPU,1100,1000,1250),
                new ComputeMonitorSnapshot.Metric(ComputeMonitorSnapshot.Resource.RAM,120000,100000,125000)));
        check(combinedGauge.metrics().stream().filter(m->m.resource()==ComputeMonitorSnapshot.Resource.OVERCLOCK).count()==1
                &&combinedGauge.metrics().stream().noneMatch(m->m.resource()==ComputeMonitorSnapshot.Resource.RAM_OVERCLOCK),
                "CPU and RAM publish exactly one Overclock bar");
        check(Math.abs(combinedGauge.metrics().stream().filter(m->m.resource()==ComputeMonitorSnapshot.Resource.OVERCLOCK).findFirst().orElseThrow().fill()-.8)<1E-6,
                "Combined bar shows the resource nearest its own headroom limit without adding bytes to nanoseconds");
        var cpuGauge=new ComputeMonitorSnapshot(true,1,List.of(
                new ComputeMonitorSnapshot.Metric(ComputeMonitorSnapshot.Resource.CPU,1250,1000,1250),
                new ComputeMonitorSnapshot.Metric(ComputeMonitorSnapshot.Resource.RAM,105000,100000,125000)));
        check(cpuGauge.metrics().getLast().fill()==1,"Reaching CPU headroom fills the combined bar even with spare RAM");
        var emptyGauge=new ComputeMonitorSnapshot(true,1,List.of(
                new ComputeMonitorSnapshot.Metric(ComputeMonitorSnapshot.Resource.CPU,500,1000,1250),
                new ComputeMonitorSnapshot.Metric(ComputeMonitorSnapshot.Resource.RAM,50000,100000,125000)));
        check(emptyGauge.metrics().getLast().resource()==ComputeMonitorSnapshot.Resource.OVERCLOCK&&emptyGauge.metrics().getLast().fill()==0,
                "Combined gauge remains empty below both base limits");
        check(combinedGauge.metrics().getFirst().limitPercent()==125&&combinedGauge.metrics().get(1).limitPercent()==125,
                "CPU and RAM retain independent effective percentage labels");
        check(ComputeMonitorSnapshot.fromTag(combinedGauge.toTag()).equals(combinedGauge),"Combined usage and effective capacities survive display serialization");
        var oldGauge=new ComputeMonitorSnapshot(true,1,List.of(
                new ComputeMonitorSnapshot.Metric(ComputeMonitorSnapshot.Resource.CPU,1100,1000),
                new ComputeMonitorSnapshot.Metric(ComputeMonitorSnapshot.Resource.RAM,120000,100000),
                new ComputeMonitorSnapshot.Metric(ComputeMonitorSnapshot.Resource.OVERCLOCK,100,250),
                new ComputeMonitorSnapshot.Metric(ComputeMonitorSnapshot.Resource.RAM_OVERCLOCK,20000,25000)));
        check(oldGauge.equals(combinedGauge),"Legacy separate CPU/RAM overclock snapshots merge without losing their effective limits");
        var simMath = new com.rieno.gadgetsandgizmos.lib.graph.GraphNodeDefinition("simulation_checks:add","math",Map.of("a","number","b","number"),Map.of("value","number"),false);
        long mathCost = SimulatedComputeProfiler.nodeBaseline(simMath);
        check(mathCost==2000,"Each registered node has a fixed reference baseline including its schema");
        check(SimulatedComputeProfiler.nodeBaseline(simMath)==mathCost,"Node baseline is stable across repeated requests");
        var simWorld = new com.rieno.gadgetsandgizmos.lib.graph.GraphNodeDefinition("simulation_checks:world","world",Map.of(),Map.of(),false);
        check(SimulatedComputeProfiler.nodeBaseline(simWorld)>mathCost,"More expensive node categories carry larger reference costs");
        SimulatedComputeProfiler.registerNodeBaseline("simulation_checks:custom",12345);
        check(SimulatedComputeProfiler.nodeBaseline(new com.rieno.gadgetsandgizmos.lib.graph.GraphNodeDefinition("simulation_checks:custom","core",Map.of(),Map.of(),false))==12345,
                "Integrations can provide an explicit per-node baseline");
        var simulatedFast = new SimulatedComputeProfiler();var simulatedSlow = new SimulatedComputeProfiler();
        var fastClock = new java.util.concurrent.atomic.AtomicLong();var slowClock = new java.util.concurrent.atomic.AtomicLong();
        var realFast = new com.rieno.gadgetsandgizmos.lib.graph.GraphProfiler(List.of("node"),fastClock::get);
        var realSlow = new com.rieno.gadgetsandgizmos.lib.graph.GraphProfiler(List.of("node"),slowClock::get);
        realFast.beginTick();realFast.beginNode(0);fastClock.addAndGet(1);realFast.endNode();realFast.endTick();
        realSlow.beginTick();realSlow.beginNode(0);slowClock.addAndGet(10000000);realSlow.endNode();realSlow.endTick();
        simulatedFast.beginTick();simulatedSlow.beginTick();for(int i=0;i<20;i++){simulatedFast.instruction(mathCost);simulatedSlow.instruction(mathCost);}
        check(realFast.lastNodeNanos()!=realSlow.lastNodeNanos()&&simulatedFast.loadNanos()==simulatedSlow.loadNanos(),
                "Diagnostic clock speed cannot affect identical simulated graph load");
        check(simulatedFast.loadNanos()==20*mathCost,"Executed node counts scale deterministic work");
        simulatedFast.beginTick();check(simulatedFast.loadNanos()==0,"A fresh tick cannot reuse previous simulated load");
        simulatedFast.instruction(Long.MAX_VALUE);check(simulatedFast.loadNanos()==SimulatedComputeProfiler.MAX_LOAD,"Simulated work saturates without overflow");
        check(SimulatedComputeProfiler.add(Long.MAX_VALUE,Long.MAX_VALUE)==SimulatedComputeProfiler.MAX_LOAD,
                "External simulated work counters cannot overflow into negative load");
        var simpleLua=SimulatedComputeProfiler.luaComplexity("local x=1+2; return x");
        var commentedLua=SimulatedComputeProfiler.luaComplexity("-- harmless formatting\n local x = 1 + 2; return x -- end");
        check(simpleLua.equals(commentedLua),"Lua formatting and comments do not create simulated work");
        var loop10=SimulatedComputeProfiler.luaComplexity("local s=0; for i=1,10 do s=s+i end return s");
        var loop1000=SimulatedComputeProfiler.luaComplexity("local s=0; for i=1,1000 do s=s+i end return s");
        check(loop10.loadNanos()>simpleLua.loadNanos()&&loop1000.loadNanos()>loop10.loadNanos(),"Lua bounds add bounded complexity only when building a cached estimate");
        var nestedLua=SimulatedComputeProfiler.luaComplexity("local s=0; for i=1,100 do for j=1,100 do s=s+i+j end end return s");
        check(nestedLua.loadNanos()>loop10.loadNanos()&&nestedLua.loadNanos()<4*loop1000.loadNanos(),"Cached nested Lua complexity stays additive");
        check(SimulatedComputeProfiler.luaComplexity("local s=0; for k,v in pairs({1,2,3}) do s=s+v end return s").loadNanos()>simpleLua.loadNanos(),
                "Generic Lua loops receive bounded simulated iteration work");
        check(SimulatedComputeProfiler.luaComplexity("return math.sin(1)").calls()>0,"Lua function calls receive explicit simulated cost");
        check(SimulatedComputeProfiler.luaComplexity("function broken(").loadNanos()>0,"Unsupported or invalid Lua cannot be billed as free work");
        check(SimulatedComputeProfiler.luaComplexity("").loadNanos()==0,"Empty Lua has no script reservation");
        var scmSmall=new SimulatedComputeProfiler.ScmWork(2,1,1,0,false);
        var scmLarge=new SimulatedComputeProfiler.ScmWork(8,4,3,2,false);
        check(SimulatedComputeProfiler.scmLoad(scmLarge)>SimulatedComputeProfiler.scmLoad(scmSmall),"SCM complexity grows with hardware and route topology");
        check(SimulatedComputeProfiler.scmLoad(scmSmall)==SimulatedComputeProfiler.scmLoad(scmSmall),"SCM cost does not depend on elapsed solver time");
        check(SimulatedComputeProfiler.scmLoad(new SimulatedComputeProfiler.ScmWork(2,1,1,0,true))>SimulatedComputeProfiler.scmLoad(scmSmall),"SCM initialization has an explicit simulated work allowance");
        try(var fastScripts=new com.rieno.gadgetsandgizmos.lib.script.ScriptSessions(id->new SimulatedSession(false));
            var slowScripts=new com.rieno.gadgetsandgizmos.lib.script.ScriptSessions(id->new SimulatedSession(true))){
            String code="local s=0; for i=1,100 do s=s+i end return s";
            fastScripts.register("code",code,Map.of(),Map.of(),true,Set.of("go"),Set.of());
            slowScripts.register("code",code,Map.of(),Map.of(),true,Set.of("go"),Set.of());
            long fastReservation=fastScripts.drainSimulatedLoadNanos(), slowReservation=slowScripts.drainSimulatedLoadNanos();
            check(fastReservation==slowReservation&&fastReservation>0,"Fast and slow Lua engines receive identical source reservations");
            check(fastScripts.drainLoadNanos()!=slowScripts.drainLoadNanos(),"Real VM timing remains available independently for diagnostics");
            fastScripts.tick((id,res)->{});slowScripts.tick((id,res)->{});
            check(fastScripts.drainSimulatedLoadNanos()==slowScripts.drainSimulatedLoadNanos(),"Async completion state does not decide simulated Lua load");
            boolean fastPulse=fastScripts.pulse("code","go"), slowPulse=slowScripts.pulse("code","go");
            check(fastPulse&&!slowPulse&&fastScripts.drainSimulatedLoadNanos()==slowScripts.drainSimulatedLoadNanos(),
                    "Execution requests cost the same even when one host's async callback slot is busy");
            fastScripts.register("library",code,Map.of(),Map.of(),false,Set.of("go"),Set.of());
            slowScripts.register("library",code,Map.of(),Map.of(),false,Set.of("go"),Set.of());
            check(fastScripts.drainSimulatedLoadNanos()==slowScripts.drainSimulatedLoadNanos(),"Execution-only library residency is deterministic");
            fastScripts.remove("code");slowScripts.remove("code");
            check(fastScripts.drainSimulatedLoadNanos()==1000&&slowScripts.drainSimulatedLoadNanos()==1000,"Non-autostart libraries reserve a fixed idle interface cost");
        }
        var boiler = ComputeCooling.BoilerSettings.DEFAULT;
        for(double temperature : new double[]{20, 40, 43, 45, 55, 65, 74, 75, 80, 86, 103}){
            double previous = net.minecraft.util.Mth.clampedLerp(4, 2.5, (temperature - 40) / 35);
            check(ComputeThermalState.cpuHeatMultiplier(temperature, 4, 2.5) == previous,
                    "Steam threshold changes preserve CPU heat generation at every operating temperature");
        }
        check(ComputeCooling.BoilerSettings.TRANSFER_REFERENCE.startTemperature() == 40
                && ComputeCooling.BoilerSettings.TRANSFER_REFERENCE.heatedTemperature() == 75
                && ComputeCooling.BoilerSettings.TRANSFER_REFERENCE.seethingTemperature() == 90,
                "Boiler transfer retains the prior thermal balance independently of output thresholds");
        check(boiler.heatedTemperature()==45&&boiler.seethingTemperature()==75,"Default boiler thresholds are 45 C heated and 75 C seething");
        check(ComputeCooling.boilerHeatLevel(39.99,9,72,boiler)==0, "A cold boiler receives no module heat");
        check(ComputeCooling.boilerHeatLevel(40,9,72,boiler)==1, "A large boiler starts with one total heat bar");
        check(ComputeCooling.boilerHeatLevel(42.5,9,72,boiler)==5, "Heat gradually increases across the boiler footprint");
        check(ComputeCooling.boilerHeatLevel(45,9,72,boiler)==9, "45 C equals ordinary heated burners under every contact");
        check(ComputeCooling.boilerHeatLevel(74.99,9,72,boiler)==9 && ComputeCooling.boilerHeatLevel(75,9,72,boiler)==18,
                "Seething begins at 75 C and doubles burner output");
        check(ComputeCooling.boilerHeatLevel(65,8,72,boiler)==8 && ComputeCooling.boilerHeatLevel(80,8,72,boiler)==16,
                "A hollow module cluster only heats through its actual contacts");
        check(ComputeCooling.boilerHeatLevel(65,9,16,boiler)==4, "Heat output respects the native boiler volume limit");
        var shifted = new ComputeCooling.BoilerSettings(45,65,95);
        check(ComputeCooling.boilerHeatLevel(40,9,72,shifted)==0 && ComputeCooling.boilerHeatLevel(65,9,72,shifted)==9
                && ComputeCooling.boilerHeatLevel(95,9,72,shifted)==18, "All boiler temperature thresholds are configurable");
        var ordered = new ComputeCooling.BoilerSettings(80,50,70);
        check(ordered.heatedTemperature()==80 && ordered.seethingTemperature()==80,
                "Conflicting config thresholds are safely raised into order");
        double tankDefault = ComputeCooling.tankCooling(95,true,true);
        check(ComputeCooling.tankCooling(95,true,true,new ComputeCooling.Settings(1,1,1,2,2,1,1),boiler)>tankDefault,
                "Tank and boiler cooling multipliers affect heat extraction");
        check(ComputeCooling.tankCooling(95,true,true,new ComputeCooling.Settings(1,1,1,0,0,1,1),boiler)==0,
                "Zero tank and boiler multipliers disable their heat extraction");
        check(ComputeCooling.tankCooling(95,true,true,new ComputeCooling.Settings(1,1,1,1,1,1,2),boiler)>tankDefault,
                "Thermal interface transfer can be tuned independently");
        var state = new ComputeThermalState();
        state.tick(true, 1, 0, 10);
        check(state.overclocked() && state.temperature() == 21 && state.energyPerTick() == 10, "Paid operation heats and reports energy");
        state.synchronize(102.9, false); state.tick(true, .2, 0, 10);
        check(state.shutdown() && !state.overclocked(), "103 C immediately trips thermal shutdown");
        var spike = new ComputeThermalState();spike.tick(true,ComputeThermalState.heatForCpuLoad(4,.1,3),0,0);
        check(spike.shutdown()&&spike.temperature()==103, "A large CPU spike trips immediately without overshooting into near-zero cooling capacity");
        spike.tick(false,0,ComputeCooling.waterCooling(103,64),0);
        check(spike.temperature()<103, "Water can cool a module after an exponential heat spike");
        state.tick(false, 0, 1, 0);
        check(state.shutdown() && state.energyPerTick() == 0, "Shutdown persists below 103 C without consuming energy");
        state.synchronize(85.1, true); state.tick(false, 0, .1, 0);
        check(!state.shutdown(), "Cooling to 85 C releases shutdown");
        state.tick(false, 0, 10000, 0);
        check(state.temperature() == 20, "Cooling cannot go below ambient");
        var transfer = ComputeCooling.TransferSettings.DEFAULT;
        double full = ComputeThermalState.heatForCpuLoad(1,.1,3);
        double hotLoad = ComputeThermalState.heatForCpuLoad(1.25,.1,3);
        check(Math.abs(full-.1)<1E-12, "CPU heat stays calibrated to configured full-load heat");
        check(hotLoad>.2, "125 percent CPU load produces over twice the full-load heat");
        check(hotLoad-full>2*(full-ComputeThermalState.heatForCpuLoad(.75,.1,3)), "Heat grows faster as CPU usage rises");
        check(ComputeThermalState.heatForCpuLoad(.5,.1,3)<.05, "Lower CPU usage benefits from the exponential heat curve");
        check(Math.abs(ComputeThermalState.heatForCpuLoad(1.25,.1,0)-.125)<1E-12, "Zero heat exponent restores the linear option");
        check(ComputeThermalState.heatForCpuLoad(1.25,.1,3)>ComputeThermalState.heatForCpuLoad(1.25,.1,1), "Heat exponent controls high-load growth");
        check(ComputeCooling.saturation(40,transfer)==1&&ComputeCooling.saturation(70,transfer)<1,
                "TIM saturation starts at its configured temperature");
        check(ComputeCooling.fanCooling(100,64,transfer)<ComputeCooling.fanCooling(100,64,
                new ComputeCooling.TransferSettings(.21,.06,.0156,.009,.018,.48,40,60,0)), "TIM saturation reduces transfer at the same temperature difference");
        check(ComputeCooling.saturation(80,transfer)<ComputeCooling.saturation(40,transfer), "Water throughput also respects TIM saturation");
        check(ComputeCooling.tankCooling(100,true,false)>ComputeCooling.tankCooling(80,true,false), "A larger temperature difference can still move more heat through a saturated TIM");
        check(ComputeCooling.waterCooling(100,16)>ComputeCooling.waterCooling(100,8), "More water overcomes some high-temperature saturation");
        check(ComputeCooling.coolingFactor(20,transfer)==0, "Cooling cannot draw heat below ambient");
        var boundedTransfer=transfer.withTemperatureBoostLimit(5);
        check(transfer.temperatureBoostLimit()==0 && boundedTransfer.temperatureBoostLimit()==5,
                "Temperature transfer bounds are opt-in and preserve existing constructors");
        check(ComputeCooling.coolingFactor(90,boundedTransfer)<ComputeCooling.coolingFactor(90,transfer),
                "The temperature boost cannot overpower hot TIM saturation");
        check(ComputeCooling.saturation(1000,boundedTransfer)>=.35 && ComputeCooling.coolingFactor(1000,boundedTransfer)>0,
                "Bounded hot cooling retains the configured TIM floor");
        check(ComputeCooling.coolingFactor(1000,boundedTransfer)<5 && ComputeCooling.coolingFactor(20,boundedTransfer)==0,
                "Heat transfer remains bounded and stops at ambient");
        check(boundedTransfer.withAmbientTemperature(43).temperatureBoostLimit()==5,
                "Changing operating ambient preserves the temperature boost limit");
        check(ComputeCooling.waterCooling(90,128,boundedTransfer)>ComputeCooling.waterCooling(90,64,boundedTransfer)
                &&ComputeCooling.fanCooling(90,256,boundedTransfer)>ComputeCooling.fanCooling(90,64,boundedTransfer),
                "Actual water throughput and fan RPM still control saturated cooling");
        var recovering=new ComputeThermalState();recovering.synchronize(103,true);
        int boundedRecovery=0;
        while(recovering.shutdown()&&boundedRecovery<200){
            recovering.tick(false,0,ComputeCooling.waterCooling(recovering.temperature(),64,boundedTransfer)/8,0,3.5);
            boundedRecovery++;
        }
        check(!recovering.shutdown()&&boundedRecovery<200&&recovering.energyPerTick()==0,
                "Bounded cooling recovers a hot cluster without consuming shutdown FE");
        var operating = transfer.withAmbientTemperature(43);
        check(transfer.ambientTemperature()==20 && operating.ambientTemperature()==43,
                "An operating baseline leaves existing cooling settings unchanged");
        check(ComputeCooling.coolingFactor(43,operating)==0 && ComputeCooling.coolingFactor(53,operating)>0,
                "Load heat dissipates above the operating baseline");
        check(Math.abs(ComputeCooling.coolingFactor(53,operating)-.5*ComputeCooling.saturation(53,operating))<1E-12,
                "TIM saturation still uses the actual cluster temperature");
        check(ComputeCooling.fanCooling(43,256,operating)==0 && ComputeCooling.waterCooling(43,64,operating)==0
                && ComputeCooling.tankCooling(43,true,true,ComputeCooling.Settings.DEFAULT,boiler,operating)==0,
                "Fans, water and radiators share the operating baseline");
        var loaded = new ComputeThermalState();loaded.synchronize(43,false);
        for(int tick=0;tick<1200;tick++) loaded.tick(true,.1,ComputeCooling.passiveCooling(loaded.temperature(),.0005,operating)
                +ComputeCooling.tankCooling(loaded.temperature(),true,true,ComputeCooling.Settings.DEFAULT,boiler,operating),3000);
        check(loaded.temperature()>43 && !loaded.shutdown(), "Executed CPU heat builds above idle with a boiler attached");
        double beforeCooling=loaded.temperature();
        loaded.tick(false,0,ComputeCooling.waterCooling(loaded.temperature(),64,transfer),0);
        check(loaded.temperature()<beforeCooling && loaded.energyPerTick()==0,
                "Unpowered cooling returns to world ambient without FE consumption");
        var unsaturated = new ComputeCooling.TransferSettings(.21,.06,.0156,.009,.018,.48,40,60,0);
        check(ComputeCooling.saturation(100,unsaturated)==1&&ComputeCooling.waterCooling(100,8,unsaturated)>ComputeCooling.waterCooling(100,8),
                "Saturation can be disabled independently");
        var stronger = new ComputeCooling.TransferSettings(.42,.12,.0312,.018,.036,.96,40,60,1.5);
        check(Math.abs(ComputeCooling.fanCooling(80,64,stronger)-2*ComputeCooling.fanCooling(80,64,transfer))<1E-12,
                "Base fan transfer controls heat moved per tick");
        check(Math.abs(ComputeCooling.waterCooling(80,8,stronger)-2*ComputeCooling.waterCooling(80,8))<1E-12,
                "Base water transfer is independently configurable");
        state = new ComputeThermalState();
        var ample = new ComputeCooling.Settings(1,1,1,5,5,1,5);
        for(int tick=0;tick<5000;tick++) state.tick(true,hotLoad,ComputeCooling.passiveCooling(state.temperature(),.0005,transfer)
                +ComputeCooling.tankCooling(state.temperature(),true,true,ample,ComputeCooling.BoilerSettings.DEFAULT),2500);
        check(!state.shutdown(), "Adequate radiator and TIM capacity sustain the exponential overclock heat");
        state = new ComputeThermalState();
        for(int tick=0;tick<5000&&!state.shutdown();tick++) state.tick(true,hotLoad*3,ComputeCooling.passiveCooling(state.temperature(),.0005,transfer)
                +ComputeCooling.tankCooling(state.temperature(),true,true),2500);
        check(state.shutdown(), "Insufficient infrastructure reaches shutdown as heat rises and transfer saturates");
        state = new ComputeThermalState();state.synchronize(95,false);
        for(int tick=0;tick<100;tick++) state.tick(true,hotLoad,ComputeCooling.waterCooling(state.temperature(),64),2500);
        check(!state.shutdown()&&state.temperature()<75, "Sufficient flowing water can recover a hot loaded module");
        check(ComputeCooling.boilerHeat(39.99) == -1 && ComputeCooling.boilerHeat(40) == 1
                && ComputeCooling.boilerHeat(45) == 1 && ComputeCooling.boilerHeat(74.99) == 1 && ComputeCooling.boilerHeat(75) == 2,
                "Boiler temperature boundaries remain compatible with existing heaters");
        check(ComputeCooling.fanConductance(256) > ComputeCooling.fanConductance(64)
                && ComputeCooling.fanConductance(1024) > ComputeCooling.fanConductance(256), "Higher RPM keeps increasing cooling without the old speed cap");
        check(ComputeCooling.fanConductance(-128) == ComputeCooling.fanConductance(128), "Fan speed strength is independent of shaft rotation sign");
        check(ComputeCooling.waterCooling(80,64) > ComputeCooling.waterCooling(80,16), "Actual water throughput changes cooling strength");
        check(ComputeCooling.waterCooling(80,16) > 60 * ComputeCooling.fanConductance(64), "Pumped water is the strongest ordinary single cooling source");
        check(ComputeCooling.tankCooling(80,true,false) > ComputeCooling.tankCooling(80,false,false), "Water-filled tanks dissipate more heat than empty tanks");
        check(ComputeCooling.tankCooling(95,true,true) > ComputeCooling.tankCooling(95,true,false), "A supplied steam engine adds active heat extraction above seething");
        var small = new ComputeThermalState();var large = new ComputeThermalState();
        for(int tick = 0; tick < 100; tick++){ small.tick(true,.1,0,0,1);large.tick(true,.1,0,0,5); }
        check(large.temperature() < small.temperature(), "A larger thermal mass soaks more heat before its temperature rises");
        small.synchronize(80,false);large.synchronize(80,false);small.tick(false,0,.1,0,1);large.tick(false,0,.1,0,5);
        check(large.temperature() > small.temperature(), "Stored heat in a larger mass takes longer to dissipate");
        var report = new ComputeBudget.Report(new ComputeBudget.Requirements(true,true,true),1250,1100,10000,0,10000,0,1000);
        check(report.cpuUsageText().equals("110% / 125%") && report.usingOverclock() && report.cpuAllows(),
                "Base-relative CPU usage identifies valid overclock headroom");
        check(report.ramCapacity()==10000&&report.ssdCapacity()==10000,"Legacy report constructors retain their original RAM and SSD capacities");
        check(ComputeBudget.Report.fromTag(report.toTag()).equals(report),"Base and effective CPU limits survive network serialization");
        var legacy = report.toTag();legacy.remove("CpuBaseCapacity");
        check(!ComputeBudget.Report.fromTag(legacy).overclocked(),"Old report packets retain their original CPU denominator");
        var exceeded = new ComputeBudget.Report(report.required(),1250,1260,10000,0,10000,0,1000);
        check(!exceeded.usingOverclock()&&!exceeded.cpuAllows(),"CPU beyond powered headroom still exceeds the enforced limit");
        var spare = new ComputeMonitorSnapshot.Metric(ComputeMonitorSnapshot.Resource.OVERCLOCK,100,250);
        check(Math.abs(spare.fill()-.4)<1E-6,"110 percent base usage fills 40 percent of a 25 percent overclock bar");
        check(new ComputeMonitorSnapshot.Metric(ComputeMonitorSnapshot.Resource.OVERCLOCK,0,250).fill()==0,
                "The overclock bar stays empty below the base CPU limit");
        var boosted = new ComputeMonitorSnapshot(true,1,List.of(new ComputeMonitorSnapshot.Metric(ComputeMonitorSnapshot.Resource.CPU,1100,1000),spare));
        check(ComputeMonitorSnapshot.fromTag(boosted.toTag()).equals(boosted),"The distinct overclock gauge survives display serialization");
        check(!report.usingOverclock(100,0),"Overclocked CPU does not hide RAM upgrade shortages");
        var boostedHardware = ComputeOverclocking.boostedCapacity(new ComputeBudget.Resources(1000,10000,20000),1.25);
        check(boostedHardware.equals(new ComputeBudget.Resources(1250,12500,20000)), "CPU and RAM overclock together while SSD capacity stays fixed");
        check(ComputeOverclocking.boostedCapacity(new ComputeBudget.Resources(Long.MAX_VALUE,Long.MAX_VALUE,123),16).ramBytes()==Long.MAX_VALUE,
                "Large RAM overclocks cannot overflow capacity");
        var memoryReport = new ComputeBudget.Report(new ComputeBudget.Requirements(true,true,true),1000,500,125*ComputeBudget.MIB,
                110*ComputeBudget.MIB,10000,0,1000,100*ComputeBudget.MIB);
        check(memoryReport.ramUsageText(0,0).equals("110% / 125%")&&memoryReport.cpuUsageText().equals("50%"),
                "RAM percentages show base-relative overclock headroom without boosting the built-in CPU");
        check(memoryReport.usingOverclock(0,0)&&memoryReport.ramAllows(0,0), "RAM-only use of headroom activates the overclock badge");
        check(ComputeBudget.Report.fromTag(memoryReport.toTag()).equals(memoryReport), "RAM base capacity survives report serialization");
        var memoryLegacy=memoryReport.toTag();memoryLegacy.remove("RamBaseCapacity");
        check(!ComputeBudget.Report.fromTag(memoryLegacy).ramOverclocked(), "Older report packets keep their RAM denominator");
        var nodeMemory = new ComputeBudget.Report(memoryReport.required(),1000,500,125*ComputeBudget.MIB,0,1000000,0,1000,100*ComputeBudget.MIB);
        check(nodeMemory.usingOverclock(22,0)&&nodeMemory.ramUsageText(22,0).equals("110% / 125%"), "Graph node memory contributes to the RAM overclock badge");
        check(!nodeMemory.ramAllows(26,0)&&!nodeMemory.usingOverclock(26,0), "Graph memory beyond effective RAM still exceeds its limit");
        var ramGauge = new ComputeMonitorSnapshot.Metric(ComputeMonitorSnapshot.Resource.RAM_OVERCLOCK,10,25);
        check(Math.abs(ramGauge.fill()-.4)<1E-6, "Legacy RAM gauge values retain their headroom fraction");
        var memorySnapshot=new ComputeMonitorSnapshot(true,1,List.of(ramGauge));
        check(ComputeMonitorSnapshot.fromTag(memorySnapshot.toTag()).equals(memorySnapshot), "Legacy RAM-only headroom becomes a combined gauge across serialization");
        var data = Map.<String,Object>of("temperature", 97.5, "overclocked", true, "thermal_shutdown", false, "energy_per_tick", 2400);
        GraphExecutionContext ctx = new GraphExecutionContext(){
            public long tick(){ return 0; }
            public GraphValue state(String key){ return GraphValue.number(0); }
            public void state(String key, GraphValue value){}
            public <T> Optional<T> service(GraphServiceKey<T> key){
                return key.equals(ComputeThermalNodes.SERVICE) ? Optional.of(key.type().cast((ComputeThermalNodes.Source)() -> data)) : Optional.empty();
            }
        };
        var out = ComputeThermalNodes.execute(ctx, Map.of());
        check(out.get("temperature").value().equals(97.5) && out.get("overclocked").value().equals(true), "Graph telemetry preserves temperature and operating state");
        var metric = new ComputeMonitorSnapshot.Metric(ComputeMonitorSnapshot.Resource.TEMPERATURE, 9750, 10300);
        var snapshot = new ComputeMonitorSnapshot(true, 2, List.of(metric));
        check(ComputeMonitorSnapshot.fromTag(snapshot.toTag()).equals(snapshot), "Display temperature survives network serialization");
        Object scope = new Object(), consumer = new Object();
        ComputeExecution.record(scope,100,consumer,5000);
        ComputeExecution.record(scope,100,consumer,2000);
        check(ComputeExecution.load(scope,100,consumer)==7000,"Graph and SCM execution accumulate in one server tick");
        check(ComputeExecution.load(scope,101,consumer)==7000,"Thermals consume actual work from the previous tick");
        check(ComputeExecution.load(scope,102,consumer)==0,"Blocked and idle execution expires independently of retained demand");
        check(ComputeExecution.load(new Object(),100,consumer)==0,"Executed CPU work cannot leak between servers");
        ComputeExecution.record(scope,102,consumer,1000);
        check(ComputeExecution.load(scope,102,consumer)==1000,"Resuming work starts a fresh sample without stale reservation heat");
        ComputeExecution.remove(consumer);
        check(ComputeExecution.load(scope,102,consumer)==0,"Removing a consumer removes execution accounting");
        check(ComputeOverclocking.thermalLoad(1250,1000,1.25)==1250,"Execution within configured OC headroom contributes heat");
        check(ComputeOverclocking.thermalLoad(1251,1000,1.25)==0,"Requests above powered headroom generate no synthetic thermal load");
        check(ComputeOverclocking.thermalLoad(Long.MAX_VALUE,1000,1.25)==0,"An extreme impossible reservation cannot cause thermal runaway");
        check(ComputeCooling.saturation(1000,transfer)>=.35,"TIM saturation retains cooling even at extreme saved temperatures");
        check(ComputeCooling.waterCooling(103,16)>ComputeCooling.waterCooling(85,16),"Water continues extracting more heat across the shutdown/restart interval");
        double boilerMass=ComputeCooling.thermalMass(8,72*(.2+.25+8*.12));
        check(boilerMass>1&&boilerMass<4,"A maximum wet boiler adds bounded practical thermal inertia");
        state=new ComputeThermalState();state.synchronize(103,true);
        int recovery=0;
        while(state.shutdown()&&recovery<200){
            state.tick(false,0,ComputeCooling.waterCooling(state.temperature(),32)/8,0,boilerMass);
            recovery++;
        }
        check(!state.shutdown()&&recovery<200,"Two modest coolant feeds recover a hot eight-module cluster within ten seconds even before boiler cooling");
        for(int tick=0;tick<1000;tick++) state.tick(true,0,ComputeCooling.waterCooling(state.temperature(),32)/8,10,boilerMass);
        check(state.temperature()<25&&!state.shutdown(),"A rejected graph remains cool after shutdown releases");
        var heatCustom=new ComputeOverclockDemand.Settings(1,1,1.1,1.15,1.2,1.3);
        var heatProfile=ComputeOverclockDemand.profile(List.of(cpu3),heatCustom);
        check(Math.abs(ComputeOverclockDemand.heat(reference,reference,1,.1,3,heatProfile,heatCustom)-measured*1.3)<1E-12,
                "CPU tier heat can be configured independently of FE pricing");
        var many = new ArrayList<ComputeResources.Hardware>();
        for(int idx=0;idx<60;idx++){many.add(cpu3);many.add(ram1);many.add(ssd1);}
        var manyProfile=ComputeOverclockDemand.profile(many,demandSettings);
        long manyCapacity=ComputeBudget.capacity(many).cpuNanos();
        int warmBill=ComputeOverclockDemand.energyCost(manyCapacity,manyCapacity,60,op,9500,90,manyProfile,demandSettings);
        check(warmBill<12000,"A large cluster at 60 C has a practical FE bill without per-upgrade temperature multiplication");
        int seethingBill=ComputeOverclockDemand.energyCost(0,manyCapacity,90,op,9500,90,manyProfile,demandSettings);
        int ambientBill=ComputeOverclockDemand.energyCost(0,manyCapacity,20,op,9500,90,manyProfile,demandSettings);
        check(seethingBill-ambientBill==9500,"Seething adds 9500 FE/t once for the entire cluster");
        check(ComputeOverclockDemand.energyCost(manyCapacity,manyCapacity,60,op,9500,90,manyProfile,demandSettings)
                ==ComputeOverclockDemand.energyCost(manyCapacity/2,manyCapacity/2,60,op,9500,90,manyProfile,demandSettings),
                "Equal utilization bills identically without clock-speed multiplication");
        double boundedHeat=ComputeOverclockDemand.heat(manyCapacity*5/4,manyCapacity,8,.1,3,manyProfile,demandSettings);
        check(boundedHeat<4,"Even sixty Tier 3 CPUs have bounded heat at full overclock utilization");
        double cooled=ComputeCooling.waterCooling(90,384)/8;
        check(cooled>boundedHeat,"Three full-speed 128 mB/t feeds can cool a large loaded cluster before adding a boiler");
        var stopped=new ComputeThermalState();stopped.energy().receiveEnergy(1000,false);stopped.synchronize(103,true);
        int stored=stopped.energy().getEnergyStored();
        check(!stopped.energyInput().canReceive()&&stopped.energyInput().receiveEnergy(600,false)==0
                &&stopped.energyInput().receiveEnergy(600,true)==0,"Shutdown rejects both real and simulated FE intake");
        check(stopped.energyInput().extractEnergy(600,false)==0&&stopped.energy().getEnergyStored()==stored,
                "External networks cannot drain the OC buffer");
        stopped.tick(false,0,.5,600);
        check(stopped.energyPerTick()==0,"Shutdown reports zero FE despite stale supplied usage");
        stopped.synchronize(85,false);
        check(stopped.energyInput().receiveEnergy(600,false)==600,"Cooling restores FE intake without replacing a cached capability");
        check(SimulatedComputeProfiler.luaComplexity("for i=1,999999999 do while true do repeat f() until false end end").loadNanos()<200000,
                "Large and nested Lua loops cannot explode simulated load or heat");
        var cached=SimulatedComputeProfiler.graphWork(100,50,200,16384,0,42);
        var smaller=SimulatedComputeProfiler.graphWork(10,5,20,1024,0,42);
        check(cached.work()>smaller.work(),"Saved node, wire and payload counts establish meaningful cached CPU demand");
        check(cached.sample(100,24)==cached.sample(100,24),"Cached RNG load is deterministic for an identical seed and game tick");
        Set<Long> variations=new HashSet<>();
        long mean=SimulatedComputeProfiler.calibratedLoad(cached.work(),24);
        for(int tick=0;tick<100;tick++){
            long sampled=cached.sample(tick,24);variations.add(sampled);
            check(sampled>=mean*.97999&&sampled<=mean*1.02001,"RNG simulation stays within two percent of cached work");
        }
        check(variations.size()>50,"A saved workload has natural variation without recounting execution");
        long sampledTotal=0;
        for(int tick=0;tick<10000;tick++) sampledTotal+=cached.sample(tick,24);
        check(Math.abs(sampledTotal/10000D/mean-1)<.003,"Narrowing RNG variance preserves the cached workload mean");
        check(SimulatedComputeProfiler.graphWork(100,50,400,16384,0,42).work()>cached.work(),"More saved connections increase the cached estimate");
        check(SimulatedComputeProfiler.graphWork(100,50,200,32768,0,42).work()>cached.work(),"Larger saved payloads increase cached data cost");
        check(SimulatedComputeProfiler.Workload.EMPTY.sample(100,24)==0,"Empty cached workloads remain idle");
        var cpuCapacity=ComputeBudget.BUILT_IN.plus(new ComputeBudget.Resources(ComputeBudget.cpuNanos(3200,4),0,0));
        var normalReport=new ComputeBudget.Report(new ComputeBudget.Requirements(true,false,false),cpuCapacity.cpuNanos(),mean,0,0,0,0);
        check(normalReport.cpuAllows()&&!normalReport.overclocked(),"A demanding saved graph fits ordinary Tier 3 CPU capacity without overclocking");
        check(mean>ComputeBudget.BUILT_IN.cpuNanos(),"The same graph needs an ordinary CPU upgrade instead of making hardware irrelevant");
        check(SimulatedComputeProfiler.calibratedLoad(50_000_000,24)>1_000_000_000,
                "Cached load can exceed the old artificial ceiling for large CPU installations");
        check(SimulatedComputeProfiler.scmWork(scmLarge,7).sample(50,24)>SimulatedComputeProfiler.scmWork(scmSmall,7).sample(50,24),
                "Cached SCM topology uses the same sampled load model");
        var simple=SimulatedComputeProfiler.graphWork(12,4,20,2400,0,42);
        long simpleMean=SimulatedComputeProfiler.calibratedLoad(simple.work(),SimulatedComputeProfiler.DEFAULT_WORK_MULTIPLIER);
        double simpleRatio=simpleMean/(double)ComputeBudget.BUILT_IN.cpuNanos();
        check(simpleRatio>.29&&simpleRatio<.31,"A simple graph formerly near 200 percent uses about 30 percent of the built-in CPU");
        for(int tick=0;tick<100;tick++){
            long load=simple.sample(tick,SimulatedComputeProfiler.DEFAULT_WORK_MULTIPLIER);
            check(load<ComputeBudget.BUILT_IN.cpuNanos()*.33,"Seeded variation keeps a simple graph comfortably within built-in capacity");
        }
        check(simple.sample(50,24)<ComputeBudget.BUILT_IN.cpuNanos(),"Existing worlds retaining multiplier 24 receive the baseline reduction");
        check(Math.abs(simple.work()/85375.0-.15)<.00001,"Cached graph costs are reduced by 85 percent without changing the configured multiplier");
        check(SimulatedComputeProfiler.scmWork(scmSmall,7).work()==(long)(SimulatedComputeProfiler.scmLoad(scmSmall)*.15),
                "SCM cached workload receives the same baseline rebalance");
        var ordinary=new ComputeBudget.Report(new ComputeBudget.Requirements(true,false,false),
                ComputeBudget.BUILT_IN.cpuNanos(),simpleMean,0,0,0,0);
        check(ordinary.cpuAllows()&&!ordinary.overclocked(),"Simple graphs need neither upgrades nor overclocking");
        System.out.println("Compute overclock checks passed: " + checks + " assertions");
    }
    private static final class SimulatedSession implements com.rieno.gadgetsandgizmos.lib.script.ScriptSession{
        private final boolean slow;
        private SimulatedSession(boolean slow){this.slow=slow;}
        public void submit(com.rieno.gadgetsandgizmos.lib.script.ScriptRequest request){}
        public void submit(com.rieno.gadgetsandgizmos.lib.script.ScriptRequest request,String port){}
        public void tick(){}
        public com.rieno.gadgetsandgizmos.lib.script.ScriptResult poll(){return null;}
        public boolean acceptsPulse(String port){return !slow;}
        public long drainLoadNanos(){return slow?100000000:1;}
        public void close(){}
    }
    private static void check(boolean value, String message){ checks++; if(!value) throw new AssertionError(message); }
}
