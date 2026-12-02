package com.rieno.gadgetsandgizmos.lib.control;

import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.simibubi.create.content.kinetics.fan.EncasedFanBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

// Measure shared radiator geometry, airflow and delivered coolant on the owning server thread
public final class ComputeCooling{
    public static final double HEATED_TEMPERATURE = 45;
    public static final double SEETHING_TEMPERATURE = 75;
    private static final int MAX_SINK_BLOCKS = 4096;
    private static final int MAX_SINK_REACH = 64;
    private ComputeCooling(){}

    // Multipliers retain the measured geometry and flow of each cooling method
    public record Settings(double fans, double water, double copper, double tanks, double boilers,
                           double thermalMass, double thermalInterface){
        public static final Settings DEFAULT = new Settings(1, 1, 1, 1, 1, 1, 1);
        public Settings{
            for(double value : new double[]{fans, water, copper, tanks, boilers, thermalMass, thermalInterface})
                if(!Double.isFinite(value) || value < 0) throw new IllegalArgumentException("Cooling multipliers must be finite and nonnegative");
        }
    }
    // Base transfer rates are thermal units per tick, before geometry and temperature saturation
    public record TransferSettings(double fanBase, double waterBase, double copperBase, double tankBase,
                                   double boilerBase, double interfaceBase, double saturationStart,
                                   double saturationRange, double saturationExponent, double minimumEfficiency,
                                   double ambientTemperature, double temperatureBoostLimit){
        public static final TransferSettings DEFAULT = new TransferSettings(.21, .06, .0156, .009, .018, .48, 40, 60, 1.5);
        public TransferSettings(double fanBase, double waterBase, double copperBase, double tankBase,
                                double boilerBase, double interfaceBase, double saturationStart, double saturationRange,
                                double saturationExponent, double minimumEfficiency, double ambientTemperature){
            this(fanBase, waterBase, copperBase, tankBase, boilerBase, interfaceBase, saturationStart, saturationRange,
                    saturationExponent, minimumEfficiency, ambientTemperature, 0);
        }
        public TransferSettings(double fanBase, double waterBase, double copperBase, double tankBase,
                                double boilerBase, double interfaceBase, double saturationStart, double saturationRange,
                                double saturationExponent, double minimumEfficiency){
            this(fanBase, waterBase, copperBase, tankBase, boilerBase, interfaceBase, saturationStart, saturationRange,
                    saturationExponent, minimumEfficiency, ComputeThermalState.AMBIENT);
        }
        public TransferSettings(double fanBase, double waterBase, double copperBase, double tankBase,
                                double boilerBase, double interfaceBase, double saturationStart, double saturationRange, double saturationExponent){
            this(fanBase, waterBase, copperBase, tankBase, boilerBase, interfaceBase, saturationStart, saturationRange, saturationExponent, .35);
        }
        public TransferSettings{
            for(double value : new double[]{fanBase, waterBase, copperBase, tankBase, boilerBase, interfaceBase, saturationExponent})
                if(!Double.isFinite(value) || value < 0) throw new IllegalArgumentException("Transfer settings must be finite and nonnegative");
            if(!Double.isFinite(minimumEfficiency) || minimumEfficiency < 0 || minimumEfficiency > 1) throw new IllegalArgumentException("Invalid minimum TIM efficiency");
            if(!Double.isFinite(ambientTemperature) || ambientTemperature < ComputeThermalState.AMBIENT || ambientTemperature > 1000)
                throw new IllegalArgumentException("Invalid cooling ambient temperature");
            if(!Double.isFinite(temperatureBoostLimit) || temperatureBoostLimit < 0)
                throw new IllegalArgumentException("Invalid cooling temperature boost limit");
            if(!Double.isFinite(saturationStart) || saturationStart < ComputeThermalState.AMBIENT
                    || !Double.isFinite(saturationRange) || saturationRange <= 0) throw new IllegalArgumentException("Invalid saturation temperature range");
        }
        public TransferSettings withAmbientTemperature(double temperature){
            return new TransferSettings(fanBase, waterBase, copperBase, tankBase, boilerBase, interfaceBase,
                    saturationStart, saturationRange, saturationExponent, minimumEfficiency, temperature, temperatureBoostLimit);
        }
        public TransferSettings withTemperatureBoostLimit(double limit){
            return new TransferSettings(fanBase, waterBase, copperBase, tankBase, boilerBase, interfaceBase,
                    saturationStart, saturationRange, saturationExponent, minimumEfficiency, ambientTemperature, limit);
        }
    }
    public record BoilerSettings(double startTemperature, double heatedTemperature, double seethingTemperature){
        public static final BoilerSettings DEFAULT = new BoilerSettings(40, HEATED_TEMPERATURE, SEETHING_TEMPERATURE);
        // Preserve the established transfer curve independently of steam-output thresholds
        public static final BoilerSettings TRANSFER_REFERENCE = new BoilerSettings(40, 75, 90);
        public BoilerSettings{
            if(!Double.isFinite(startTemperature) || !Double.isFinite(heatedTemperature) || !Double.isFinite(seethingTemperature)
                    || startTemperature <= ComputeThermalState.AMBIENT || heatedTemperature <= ComputeThermalState.AMBIENT
                    || seethingTemperature <= ComputeThermalState.AMBIENT) throw new IllegalArgumentException("Boiler temperatures must exceed ambient");
            heatedTemperature = Math.max(startTemperature, heatedTemperature);
            seethingTemperature = Math.max(heatedTemperature, seethingTemperature);
        }
    }

    // Cooling and thermal mass are normalized to one physical module host
    public record Sample(double cooling, double thermalMass, long coolantFlow, int fans, int copperBlocks,
                         int tankBlocks, int boilerBlocks, double waterMilliBuckets){
        public static final Sample EMPTY = new Sample(0, 1, 0, 0, 0, 0, 0, 0);
    }

    public static double cooling(Level level, BlockPos pos, double temperature, ComputeThermalState state){
        return sample(level, Map.of(pos.immutable(), state), temperature, Settings.DEFAULT, BoilerSettings.TRANSFER_REFERENCE, TransferSettings.DEFAULT).cooling();
    }
    public static double cooling(Level level, Collection<? extends ComputeOverclocking.Source> modules, double temperature){
        return sample(level, modules, temperature).cooling();
    }
    public static Sample sample(Level level, Collection<? extends ComputeOverclocking.Source> modules, double temperature){
        var first = modules.stream().findFirst().orElse(null);
        return sample(level, modules, temperature, first == null ? Settings.DEFAULT : first.coolingSettings(),
                first == null ? BoilerSettings.TRANSFER_REFERENCE : first.boilerCoolingSettings(),
                first == null ? TransferSettings.DEFAULT : first.transferSettings());
    }
    public static Sample sample(Level level, Collection<? extends ComputeOverclocking.Source> modules, double temperature,
                                Settings settings, BoilerSettings boiler){
        var first = modules.stream().findFirst().orElse(null);
        return sample(level, modules, temperature, settings, boiler, first == null ? TransferSettings.DEFAULT : first.transferSettings());
    }
    public static Sample sample(Level level, Collection<? extends ComputeOverclocking.Source> modules, double temperature,
                                Settings settings, BoilerSettings boiler, TransferSettings transfer){
        Map<BlockPos, ComputeThermalState> hosts = new LinkedHashMap<>();
        for(var module : modules) if(module instanceof BlockEntity block) hosts.put(block.getBlockPos().immutable(), module.thermalState());
        return sample(level, hosts, temperature, settings, boiler, transfer);
    }

    private static Sample sample(Level level, Map<BlockPos, ComputeThermalState> hosts, double temperature, Settings settings, BoilerSettings boiler, TransferSettings transfer){
        if(level == null || level.isClientSide || hosts.isEmpty()) return Sample.EMPTY;
        double factor = coolingFactor(temperature, transfer);
        long waterFlow = 0;
        for(var state : hosts.values()) waterFlow += state.processCoolant();
        double cooling = waterCooling(temperature, waterFlow, transfer) * settings.water();
        var environment = environment(level, hosts, settings, transfer);
        for(var radiator : environment.radiators) cooling += radiator.cooling(temperature, boiler, transfer);
        cooling += factor * environment.direct;
        return new Sample(cooling / hosts.size(), environment.mass, waterFlow, environment.fans,
                environment.copper, environment.tanks, environment.boilers, environment.water);
    }

    private static final Map<Level, Map<BlockPos, Environment>> ENVIRONMENTS = new java.util.WeakHashMap<>();

    // Geometry may be retained briefly; callers changing a layout can request an immediate rescan
    public static void invalidate(Level level){ ENVIRONMENTS.remove(level); }

    private static Environment environment(Level level, Map<BlockPos, ComputeThermalState> hosts, Settings settings, TransferSettings transfer){
        BlockPos anchor = null;
        for(var pos : hosts.keySet()) if(anchor == null || pos.compareTo(anchor) < 0) anchor = pos;
        var cached = ENVIRONMENTS.computeIfAbsent(level, ignored -> new HashMap<>());
        long tick = level.getGameTime();
        var previous = cached.get(anchor);
        if(previous != null && tick >= previous.tick && tick - previous.tick < 20
                && previous.hosts.equals(hosts.keySet()) && previous.settings.equals(settings) && previous.transfer.equals(transfer)) return previous;
        var radiators = new ArrayList<Radiator>();
        Map<BlockPos, Radiator> targets = new HashMap<>();
        hosts.keySet().forEach(pos -> targets.put(pos, null));
        Map<BlockPos, TankInfo> tanks = new HashMap<>();
        Set<BlockPos> visited = new HashSet<>();
        int floor = hosts.keySet().stream().mapToInt(BlockPos::getY).min().orElse(0), blocks = 0;
        for(var host : hosts.keySet()){
            var queue = new ArrayDeque<Step>(); queue.add(new Step(host.above(), 0));
            var radiator = new Radiator();
            while(!queue.isEmpty() && blocks < MAX_SINK_BLOCKS && visited.size() < MAX_SINK_BLOCKS * 7){
                var step = queue.removeFirst(); var pos = step.pos;
                if(step.depth > MAX_SINK_REACH || pos.getY() <= floor || hosts.containsKey(pos)
                        || !visited.add(pos) || !level.hasChunkAt(pos)) continue;
                Cell cell = cell(level, pos, tanks);
                if(cell == null) continue;
                radiator.cells.put(pos, cell); targets.put(pos, radiator); blocks++;
                for(var direction : Direction.values()) queue.add(new Step(pos.relative(direction), step.depth + 1));
            }
            if(!radiator.cells.isEmpty()) radiators.add(radiator);
        }
        for(var radiator : radiators) radiator.measure(level, hosts.keySet(), settings, transfer);
        var airflow = fans(level, targets, settings, transfer);
        int copper = 0, tankBlocks = 0, boilerBlocks = 0;
        double mass = hosts.size(), water = 0;
        for(var radiator : radiators){
            copper += radiator.copper; tankBlocks += radiator.tanks; boilerBlocks += radiator.boilers;
            mass += radiator.mass * settings.thermalMass(); water += radiator.water;
        }
        var next = new Environment(tick, Set.copyOf(hosts.keySet()), settings, transfer, radiators, airflow.direct,
                airflow.fans, copper, tankBlocks, boilerBlocks, thermalMass(hosts.size(), mass - hosts.size()), water);
        cached.put(anchor, next);
        return next;
    }
    private record Environment(long tick, Set<BlockPos> hosts, Settings settings, TransferSettings transfer,
            java.util.List<Radiator> radiators, double direct, int fans, int copper, int tanks, int boilers, double mass, double water){}

    private static Cell cell(Level level, BlockPos pos, Map<BlockPos, TankInfo> tanks){
        var block = level.getBlockState(pos).getBlock();
        if(block instanceof WeatheringCopper || block == Blocks.WAXED_COPPER_BLOCK || block == Blocks.WAXED_EXPOSED_COPPER
                || block == Blocks.WAXED_WEATHERED_COPPER || block == Blocks.WAXED_OXIDIZED_COPPER) return new Cell(null);
        if(!(level.getBlockEntity(pos) instanceof FluidTankBlockEntity tank)) return null;
        var controllerPos = tank.getController();
        if(controllerPos != null && !level.hasChunkAt(controllerPos)) return null;
        var controller = tank.getControllerBE();
        if(controller == null) return null;
        return new Cell(tanks.computeIfAbsent(controller.getBlockPos(), key -> {
            var storage = controller.getTankInventory();
            long water = 0;
            for(int idx = 0; idx < storage.getTanks(); idx++){
                var fluid = storage.getFluidInTank(idx);
                if(fluid.is(FluidTags.WATER)) water += fluid.getAmount();
            }
            int size = Math.max(1, controller.getTotalTankSize());
            boolean boiler = controller.boiler.attachedEngines > 0;
            double flow = boiler ? Math.max(0, controller.boiler.waterSupply) : 0;
            double wet = Math.clamp(water / (double)Math.max(1, storage.getCapacity()), 0, 1);
            if(boiler) wet = Math.max(wet, Math.min(1, flow / 10));
            return new TankInfo(key, boiler, wet, water / (double)size, flow);
        }));
    }

    // Enumerate only already loaded chunks; each blowing fan contributes once at its first exposed target
    private static Airflow fans(Level level, Map<BlockPos, Radiator> targets, Settings settings, TransferSettings transfer){
        if(!(level instanceof ServerLevel server)) return new Airflow(0, 0);
        int range = Math.clamp(com.simibubi.create.infrastructure.config.AllConfigs.server().kinetics.fanPushDistance.get(), 1, 256);
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for(var pos : targets.keySet()){
            minX = Math.min(minX, pos.getX()); maxX = Math.max(maxX, pos.getX());
            minZ = Math.min(minZ, pos.getZ()); maxZ = Math.max(maxZ, pos.getZ());
        }
        int count = 0; double direct = 0;
        for(int x = Math.floorDiv(minX - range, 16); x <= Math.floorDiv(maxX + range, 16); x++)
            for(int z = Math.floorDiv(minZ - range, 16); z <= Math.floorDiv(maxZ + range, 16); z++){
                var chunk = server.getChunkSource().getChunkNow(x, z);
                if(chunk == null) continue;
                for(var entity : chunk.getBlockEntities().values()){
                    if(!(entity instanceof EncasedFanBlockEntity fan) || fan.isRemoved() || fan.getSpeed() == 0) continue;
                    var air = fan.getAirCurrent();
                    if(air == null || !air.pushing || air.direction == null || !Float.isFinite(air.maxDistance) || air.maxDistance <= 0) continue;
                    int reach = Math.min(range, (int)Math.ceil(air.maxDistance) + 1);
                    for(int distance = 1; distance <= reach; distance++){
                        var point = fan.getBlockPos().relative(air.direction, distance);
                        if(!level.hasChunkAt(point)) break;
                        if(targets.containsKey(point)){
                            double strength = fanScale(fan.getSpeed()) * transfer.fanBase() * settings.fans();
                            var radiator = targets.get(point);
                            if(radiator == null) direct += strength; else radiator.airflow += strength;
                            count++; break;
                        }
                        if(!level.getBlockState(point).getCollisionShape(level, point).isEmpty()) break;
                    }
                }
            }
        return new Airflow(count, direct);
    }

    public static double fanConductance(double rpm){
        return Double.isFinite(rpm) ? .0035 * Math.sqrt(Math.abs(rpm) / 64) : 0;
    }
    private static double fanScale(double rpm){ return Double.isFinite(rpm) ? Math.sqrt(Math.abs(rpm) / 64) : 0; }
    public static double fanCooling(double temperature, double rpm, TransferSettings settings){
        return coolingFactor(temperature, settings) * fanScale(rpm) * settings.fanBase();
    }
    public static double waterCooling(double temperature, long milliBuckets){ return waterCooling(temperature, milliBuckets, TransferSettings.DEFAULT); }
    public static double waterCooling(double temperature, long milliBuckets, TransferSettings settings){
        return coolingFactor(temperature, settings) * Math.max(0, milliBuckets) * settings.waterBase();
    }
    public static double saturation(double temperature, TransferSettings settings){
        if(!Double.isFinite(temperature)) return 0;
        double rise = Math.max(0, temperature - settings.saturationStart()) / settings.saturationRange();
        return settings.minimumEfficiency() + (1 - settings.minimumEfficiency()) * Math.exp(-settings.saturationExponent() * rise);
    }
    public static double coolingFactor(double temperature, TransferSettings settings){
        double delta = Double.isFinite(temperature) ? Math.max(0, temperature - settings.ambientTemperature()) : 0;
        double driving = delta / 20;
        // Bound temperature-driven transfer so hotter TIMs cannot cancel their own saturation loss
        if(settings.temperatureBoostLimit() > 0) driving /= 1 + driving / settings.temperatureBoostLimit();
        return driving * saturation(temperature, settings);
    }
    // Large radiators add heat capacity without making recovery time grow without bound
    public static double thermalMass(int hosts, double addedMass){
        if(hosts < 1 || !Double.isFinite(addedMass) || addedMass < 0) throw new IllegalArgumentException("Invalid radiator mass");
        return 1 + Math.log1p(addedMass / hosts);
    }
    public static double passiveCooling(double temperature, double coefficient, TransferSettings settings){
        return Math.max(0, coefficient) * 60 * coolingFactor(temperature, settings);
    }
    private static double transfer(double temperature, double contactRate, double sinkRate, TransferSettings settings){
        return contactRate <= 0 || sinkRate <= 0 ? 0 : coolingFactor(temperature, settings) / (1 / contactRate + 1 / sinkRate);
    }

    // Retain the single-tank API; connected geometry is measured by sample instead
    public static double tankCooling(double temperature, boolean wet, boolean steamEngine){
        return tankCooling(temperature, wet, steamEngine, Settings.DEFAULT, BoilerSettings.TRANSFER_REFERENCE);
    }
    public static double tankCooling(double temperature, boolean wet, boolean steamEngine, Settings settings, BoilerSettings boiler){
        return tankCooling(temperature, wet, steamEngine, settings, boiler, TransferSettings.DEFAULT);
    }
    public static double tankCooling(double temperature, boolean wet, boolean steamEngine, Settings settings, BoilerSettings boiler, TransferSettings transfer){
        double rate = 5 * transfer.tankBase() * (wet ? 2 : 1) * settings.tanks();
        if(steamEngine && wet){
            rate += transfer.boilerBase() / 12 * settings.boilers();
            rate += 5 * transfer.boilerBase() * Math.clamp((temperature - boiler.seethingTemperature()) / 60, 0, 1) * settings.boilers();
        }
        return transfer(temperature, transfer.interfaceBase() * .75 * settings.thermalInterface(), rate, transfer);
    }

    public static void refreshBoiler(Level level, BlockPos pos){
        var above = pos.above();
        if(!level.hasChunkAt(above) || !(level.getBlockEntity(above) instanceof FluidTankBlockEntity tank)) return;
        var controllerPos = tank.getController();
        if(controllerPos != null && !level.hasChunkAt(controllerPos)) return;
        var controller = tank.getControllerBE();
        if(controller != null) controller.boiler.needsHeatLevelUpdate = true;
    }
    public static float boilerHeat(UpgradeModule module){
        if(!(module instanceof ComputeOverclocking.Source source) || !source.overclockSettings().enabled()) return -1;
        if(!(module instanceof BlockEntity entity) || entity.getLevel() == null)
            return boilerHeat(source.thermalState().temperature(), source.boilerSettings());
        var level = entity.getLevel(); var pos = entity.getBlockPos();
        if(!level.hasChunkAt(pos.above()) || !(level.getBlockEntity(pos.above()) instanceof FluidTankBlockEntity tank))
            return boilerHeat(source.thermalState().temperature(), source.boilerSettings());
        var controllerPos = tank.getController();
        if(controllerPos != null && !level.hasChunkAt(controllerPos)) return -1;
        var controller = tank.getControllerBE();
        if(controller == null || controller.getBlockPos().getY() != pos.getY() + 1) return -1;
        var heaters = new ArrayList<Heater>();
        for(int x = 0; x < controller.getWidth(); x++) for(int z = 0; z < controller.getWidth(); z++){
            var contact = controller.getBlockPos().offset(x, -1, z);
            var member = UpgradeModuleConnections.find(level, contact);
            if(member instanceof ComputeOverclocking.Source other && other.overclockSettings().enabled()
                    && other.thermalState().temperature() >= other.boilerSettings().startTemperature()) heaters.add(new Heater(contact, other));
        }
        if(heaters.isEmpty()) return -1;
        // Create truncates each heater separately; allocate whole heat units across the shared footprint
        int limit = Math.max(1, controller.boiler.getMaxHeatLevelForBoilerSize(controller.getTotalTankSize()));
        double cumulative = 0;
        for(var heater : heaters){
            double next = cumulative + boilerStrength(heater.source.thermalState().temperature(), heaters.size(), heater.source.boilerSettings());
            if(heater.pos.equals(pos)){
                int heat = Math.min(limit, (int)Math.floor(next + 1E-7)) - Math.min(limit, (int)Math.floor(cumulative + 1E-7));
                return heat > 0 ? heat : -1;
            }
            cumulative = next;
        }
        return -1;
    }
    public static float boilerHeat(double temperature){ return boilerHeat(temperature, BoilerSettings.DEFAULT); }
    // Only changing output strength needs a boiler recalculation; temperatures between plateaus do not
    public static double boilerSignal(double temperature, BoilerSettings settings){
        if(!Double.isFinite(temperature) || temperature < settings.startTemperature()) return -1;
        if(temperature >= settings.seethingTemperature()) return 2;
        if(temperature >= settings.heatedTemperature()) return 1;
        return (temperature - settings.startTemperature()) / (settings.heatedTemperature() - settings.startTemperature());
    }
    public static float boilerHeat(double temperature, BoilerSettings settings){
        return temperature >= settings.seethingTemperature() ? 2 : temperature >= settings.startTemperature() ? 1 : -1;
    }
    public static int boilerHeatLevel(double temperature, int contacts, int tankBlocks, BoilerSettings settings){
        if(contacts <= 0) return 0;
        int limit = Math.max(1, Math.min(18, tankBlocks / 4));
        return Math.min(limit, (int)Math.floor(contacts * boilerStrength(temperature, contacts, settings) + 1E-7));
    }
    private static double boilerStrength(double temperature, int contacts, BoilerSettings settings){
        if(!Double.isFinite(temperature) || temperature < settings.startTemperature()) return 0;
        if(temperature >= settings.seethingTemperature()) return 2;
        if(temperature >= settings.heatedTemperature()) return 1;
        double progress = (temperature - settings.startTemperature()) / (settings.heatedTemperature() - settings.startTemperature());
        return (1 + progress * (contacts - 1)) / contacts;
    }
    private record Heater(BlockPos pos, ComputeOverclocking.Source source){}

    private record Airflow(int fans, double direct){}
    private record Step(BlockPos pos, int depth){}
    private record TankInfo(BlockPos controller, boolean boiler, double wet, double water, double flow){}
    private record Cell(TankInfo tank){}
    private static final class Radiator{
        final Map<BlockPos, Cell> cells = new HashMap<>();
        int copper, tanks, boilers;
        double mass, water, contact, surface, boiling, airflow;
        void measure(Level level, Set<BlockPos> hosts, Settings settings, TransferSettings transfer){
            Set<BlockPos> supplied = new HashSet<>();
            for(var entry : cells.entrySet()){
                var pos = entry.getKey(); var tank = entry.getValue().tank;
                if(tank == null){ copper++; mass += .35; }
                else{
                    tanks++; if(tank.boiler) boilers++;
                    water += tank.water; mass += .2 + tank.water / 1000 * .12;
                    if(tank.boiler){
                        mass += tank.wet * .25; surface += transfer.boilerBase() / 12 * tank.wet * settings.boilers();
                        if(supplied.add(tank.controller)) surface += tank.flow * transfer.boilerBase() / 15 * settings.boilers();
                    }
                }
                for(var direction : Direction.values()){
                    var next = pos.relative(direction);
                    if(hosts.contains(next)){ contact += transfer.interfaceBase() * (tank == null ? 1 : .75) * settings.thermalInterface(); continue; }
                    if(cells.containsKey(next) || !level.hasChunkAt(next)
                            || !level.getBlockState(next).getCollisionShape(level, next).isEmpty()) continue;
                    if(tank == null) surface += transfer.copperBase() * settings.copper();
                    else{
                        surface += transfer.tankBase() * (1 + tank.wet) * settings.tanks();
                        if(tank.boiler) boiling += tank.wet * transfer.boilerBase() * settings.boilers();
                    }
                }
            }
        }
        double cooling(double temperature, BoilerSettings boiler, TransferSettings settings){
            double rate = surface + airflow + boiling * Math.clamp((temperature - boiler.startTemperature()) / Math.max(1, boiler.seethingTemperature() - boiler.startTemperature()), 0, 2);
            return transfer(temperature, contact, rate, settings);
        }
    }
}
