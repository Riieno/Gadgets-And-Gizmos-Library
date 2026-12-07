package com.rieno.gadgetsandgizmos.lib.inventory;

import com.rieno.gadgetsandgizmos.lib.power.AttachedEnergyInventory;
import com.rieno.gadgetsandgizmos.lib.power.CombinedEnergyStorage;
import com.rieno.gadgetsandgizmos.lib.power.ConnectorOutputLimits;
import com.rieno.gadgetsandgizmos.lib.power.ElectricalStorage;
import com.rieno.gadgetsandgizmos.lib.power.EnergyItemInventory;
import com.rieno.gadgetsandgizmos.lib.power.EnergyItemStorage;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.List;
import java.util.Map;

// Exercise adapted container controls, real transfers and persistent charging rows
public final class ContainerStorageChecks{
    private static int checks;

    public static void main(String[] args){
        net.neoforged.fml.loading.LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        selectionAdapters();
        transferReadings();
        chargingRows();
        coolantSnapshots();
        distributedEnergy();
        indexedEnergy();
        energyTransfers();
        System.out.println("Container storage checks passed: " + checks + " assertions");
    }

    private static void distributedEnergy(){
        var cells = new java.util.ArrayList<long[]>();
        for(int idx = 0; idx < 81; idx++) cells.add(new long[]{0});
        var members = new java.util.concurrent.atomic.AtomicReference<>(List.copyOf(cells));
        int[] reads = {0}, writes = {0};
        var storage = new com.rieno.gadgetsandgizmos.lib.power.DistributedEnergyStorage<>(members::get,
                cell -> { reads[0]++; return cell[0]; }, (cell, val) -> { writes[0]++; cell[0] = val; },
                count -> 10_000_000L + (count - 1) * 4_990_000_000L / 80);
        check(storage.getMaxEnergyStored() == 5_000_000_000L, "Full batteries retain capacity above the FE integer range");
        check(storage.receiveEnergy(Long.MAX_VALUE, true) == 5_000_000_000L && writes[0] == 0,
                "Simulating distributed insertion changes no members");
        check(storage.receiveEnergy(Long.MAX_VALUE, false) == 5_000_000_000L, "Full distributed capacity can be inserted");
        int before = reads[0];
        for(int idx = 0; idx < 1000; idx++){
            storage.getEnergyStored(); storage.getMaxEnergyStored(); storage.extractEnergy(42, true); storage.receiveEnergy(42, true);
        }
        check(reads[0] == before, "Repeated totals and simulations never rescan unchanged members");
        var random = new java.util.Random(57291);
        for(int idx = 0; idx < 3000; idx++){
            boolean receive = random.nextBoolean(), simulate = random.nextInt(4) == 0;
            long amount = random.nextLong(100_000_000L);
            long prev = cells.stream().mapToLong(cell -> cell[0]).sum();
            long moved = receive ? storage.receiveEnergy(amount, simulate) : storage.extractEnergy(amount, simulate);
            long after = cells.stream().mapToLong(cell -> cell[0]).sum();
            check(moved >= 0 && moved <= amount && after == prev + (simulate ? 0 : receive ? moved : -moved),
                    "Distributed transfers conserve exact member energy");
            check(storage.getEnergyStored() == after && after >= 0 && after <= storage.getMaxEnergyStored(),
                    "Incremental totals match the persisted member values");
        }
        long[] retained = cells.getFirst();
        members.set(List.of(retained));
        check(storage.getEnergyStored() == retained[0] && storage.getMaxEnergyStored() == 10_000_000L,
                "Splitting a battery rebuilds totals without discarding retained energy");
        retained[0] = 1234;
        storage.invalidate();
        check(storage.getEnergyStored() == 1234, "Reading saved member data can invalidate aggregate accounting");
        members.set(List.of());
        check(storage.getEnergyStored() == 0 && storage.getMaxEnergyStored() == 0
                && storage.receiveEnergy(10, false) == 0, "Unloaded membership exposes no phantom storage");
    }

    private static void indexedEnergy(){
        var source = new EnergyStorage(1000);
        var first = CombinedEnergyStorage.adapt(source);
        var second = CombinedEnergyStorage.adapt(source);
        var members = new java.util.concurrent.atomic.AtomicReference<>(List.of(first, second));
        var combined = CombinedEnergyStorage.indexed(members::get);
        check(combined.getMaxEnergyStored() == 1000 && combined.receiveEnergy(1500, true) == 1000,
                "Indexed snapshots deduplicate multiple adapters for one store");
        combined.receiveEnergy(800, false);
        check(combined.getEnergyStored() == 800 && combined.extractEnergy(1000, true) == 800,
                "Simulations do not duplicate energy through aliases");
        members.set(List.of());
        check(!combined.canReceive() && combined.extractEnergy(1, false) == 0, "Replaced membership removes stale handlers");
        boolean[] enabled = {true};
        var live = new EnergyStorage(1000){
            @Override public boolean canReceive(){ return enabled[0]; }
        };
        members.set(List.of(CombinedEnergyStorage.adapt(live)));
        check(combined.canReceive(), "Live capability permissions are queried through indexed storage");
        enabled[0] = false;
        check(!combined.canReceive() && combined.receiveEnergy(10, false) == 0,
                "Permissions can change within one membership snapshot");
    }

    private static void energyTransfers(){
        var source = new EnergyStorage(1000);
        source.receiveEnergy(1000, false);
        var limited = new EnergyStorage(1000, 70, 0);
        check(com.rieno.gadgetsandgizmos.lib.power.EnergyTransfer.transfer(source, limited) == 70
                && source.getEnergyStored() == 930 && limited.getEnergyStored() == 70,
                "Single-output routing preserves receiver transfer limits and exact conservation");
        check(com.rieno.gadgetsandgizmos.lib.power.EnergyTransfer.transfer(source, source) == 0,
                "A single-output transfer rejects its own storage");
        var changing = new EnergyStorage(1000, 1000, 0){
            @Override public int receiveEnergy(int amount, boolean simulate){ return super.receiveEnergy(simulate ? amount : Math.min(amount, 20), simulate); }
        };
        check(com.rieno.gadgetsandgizmos.lib.power.EnergyTransfer.transfer(source, changing) == 20
                && source.getEnergyStored() == 910, "A receiver accepting less than simulated refunds unused energy");
    }
    private static void coolantSnapshots(){
        var first = new SharedCapacityFluidTank(4000, fluid -> {}); var second = new SharedCapacityFluidTank(4000, fluid -> {});
        var members = new java.util.ArrayList<>(List.of(first, second));
        var combined = new CombinedFluidTank(() -> members);
        first.fill(new FluidStack(Fluids.WATER, 500), FluidAction.EXECUTE); second.fill(new FluidStack(Fluids.WATER, 200), FluidAction.EXECUTE);
        second.fill(new FluidStack(Fluids.LAVA, 100), FluidAction.EXECUTE);
        check(combined.getTanks() == 2 && combined.getFluidInTank(0).getAmount() == 700 && combined.getFluidInTank(1).getAmount() == 100,
                "Coolant snapshots merge equal fluids while preserving distinct fluids and ordering");
        var previous = combined.getFluidInTank(0);
        for(int idx = 0; idx < 1000; idx++) check(combined.getFluidInTank(0) == previous, "Unchanged tank revisions reuse the merged contents without aggregation");
        first.drain(100, FluidAction.SIMULATE); check(combined.getFluidInTank(0) == previous, "Simulated coolant transfer leaves the cached snapshot intact");
        first.drain(100, FluidAction.EXECUTE); check(combined.getFluidInTank(0).getAmount() == 600 && combined.getFluidInTank(0) != previous,
                "Executed coolant transfer invalidates the snapshot immediately");
        members.remove(second); check(combined.getTanks() == 1 && combined.getFluidInTank(0).getAmount() == 400, "Tank membership changes immediately remove detached coolant");
        first.setFluid(FluidStack.EMPTY); check(combined.getTanks() == 1 && combined.getFluidInTank(0).isEmpty(), "Empty networks retain their required virtual tank");
    }

    private static void selectionAdapters(){
        var target = new ChestBlockEntity(BlockPos.ZERO, Blocks.CHEST.defaultBlockState());
        var tank = new SharedCapacityFluidTank(4000, fluid -> {});
        tank.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);
        tank.fill(new FluidStack(Fluids.LAVA, 500), FluidAction.EXECUTE);
        var adapter = new Adapter(target, new ResourceRouting.Pool(List.of(), List.of(tank), List.of()));
        LocalResourceStorages.register(entity -> entity == target ? adapter : null);
        check(FluidSelectionStorage.find(target) == adapter, "Converted tanks resolve the same selection API as native tanks");
        check(FuelResourceStorage.find(target) == adapter, "SCM resolves a converted tank's fuel adapter");
        check(FluidExtractionPolicy.find(target) == adapter, "Pump selection resolves through the resource adapter");
        check(EnergyItemStorage.find(target) == adapter, "Converted batteries resolve persistent charging slots");
        check(ElectricalStorage.find(target) == adapter, "Converted batteries resolve connector settings");
        check(FluidSelectionStorage.find(null) == null && FuelResourceStorage.find(null) == null
                && EnergyItemStorage.find(null) == null && ElectricalStorage.find(null) == null,
                "Missing storage is an ordinary unavailable state");
        adapter.selectFluid(true, " minecraft:lava ");
        var fuel = adapter.fuelResources().fluids().getFirst();
        check(fuel.drain(100, FluidAction.SIMULATE).getFluid() == Fluids.LAVA, "SCM uses the chosen fluid");
        check(fuel.drain(new FluidStack(Fluids.WATER, 100), FluidAction.EXECUTE).isEmpty(),
                "An exact fuel request cannot bypass the selection");
        check(tank.getFluidAmount() == 1500, "Fuel simulations preserve contents");
        adapter.selectFluid(true, "minecraft:water");
        check(fuel.drain(100, FluidAction.SIMULATE).getFluid() == Fluids.WATER, "Cached fuel views follow changed selections");
        adapter.selectFluid(false, "minecraft:lava");
        check(adapter.allowsFluidExtraction(new FluidStack(Fluids.LAVA, 1))
                && !adapter.allowsFluidExtraction(new FluidStack(Fluids.WATER, 1)), "Pump output follows its own selection");
        adapter.selectFluid(false, "");
        check(adapter.allowsFluidExtraction(new FluidStack(Fluids.WATER, 1)), "Automatic pump selection accepts stored fluids");
        check(FluidSelectionStorage.registeredFluid(null).isEmpty()
                && FluidSelectionStorage.registeredFluid(" ").isEmpty(), "Empty selections reset to automatic");
        for(String id : List.of("missing:no_fluid", "minecraft:empty", "bad fluid")){
            try{
                adapter.selectFluid(true, id);
                throw new AssertionError("Invalid selections must be rejected");
            }catch(IllegalArgumentException expected){ checks++; }
        }
        check(adapter.fuelFluid().equals("minecraft:water"), "Rejected selections retain the prior fuel");
        check(SharedFluidCapacity.capacity(tank) == 4000, "Mixed fluids count their shared capacity once");
        adapter.electricalChanged();
        check(adapter.changed == 1, "Connector mutations save through the adapter callback");
    }

    private static void transferReadings(){
        long[] time = {100};
        var items = new ItemStackHandler(2);
        var tank = new SharedCapacityFluidTank(4000, fluid -> {});
        var energy = new EnergyStorage(10000);
        var raw = new ResourceRouting.Pool(List.of(items), List.of(tank), List.of(energy));
        var tracked = new TransferTrackedResources(() -> raw, () -> time[0]);
        var pool = tracked.localResources();
        check(tracked.localResources() == pool, "Repeated probes retain physical handler identities");
        pool.items().getFirst().insertItem(0, new ItemStack(Items.COBBLESTONE, 20), true);
        pool.fluids().getFirst().fill(new FluidStack(Fluids.WATER, 200), FluidAction.SIMULATE);
        pool.energy().getFirst().receiveEnergy(400, true);
        time[0]++;
        check(tracked.transferRates().equals(TransferMeter.Rates.ZERO), "Simulations never contribute transfer rates");
        pool.items().getFirst().insertItem(0, new ItemStack(Items.COBBLESTONE, 20), false);
        pool.items().getFirst().extractItem(0, 5, false);
        pool.fluids().getFirst().fill(new FluidStack(Fluids.WATER, 200), FluidAction.EXECUTE);
        pool.fluids().getFirst().drain(new FluidStack(Fluids.WATER, 50), FluidAction.EXECUTE);
        pool.energy().getFirst().receiveEnergy(400, false);
        pool.energy().getFirst().extractEnergy(100, false);
        check(tracked.transferRates().equals(TransferMeter.Rates.ZERO), "Current partial ticks do not affect readings");
        time[0]++;
        check(tracked.transferRates().input() == 31 && tracked.transferRates().output() == 7.75,
                "Item, fluid and FE adapters count accepted input and output independently");
        check(items.getStackInSlot(0).getCount() == 15 && tank.getFluidAmount() == 150
                && energy.getEnergyStored() == 300, "Tracked handlers mutate the original storage");
        pool.fluids().getFirst().fill(new FluidStack(Fluids.LAVA, 300), FluidAction.EXECUTE);
        check(SharedFluidCapacity.capacity(pool.fluids().getFirst()) == 4000,
                "Transfer decoration preserves shared fluid capacity");
        time[0] += TransferMeter.WINDOW_TICKS + 1;
        check(tracked.transferRates().equals(TransferMeter.Rates.ZERO), "Idle converted containers return to zero throughput");
    }

    private static void chargingRows(){
        var discharge = new EnergyStorage(1000);
        discharge.receiveEnergy(600, false);
        var charge = new EnergyStorage(1000);
        var inventory = new EnergyItemInventory(() -> {}, stack -> stack.is(Items.STICK) ? discharge
                : stack.is(Items.BLAZE_ROD) ? charge : null);
        inventory.insertItem(0, new ItemStack(Items.STICK), false);
        inventory.insertItem(9, new ItemStack(Items.BLAZE_ROD), false);
        var storage = new EnergyStorage(1000);
        inventory.tick(storage);
        check(discharge.getEnergyStored() == 0 && charge.getEnergyStored() == 600,
                "Discharge and charge rows transfer real energy through their host");
        check(inventory.getSlotLimit(0) == 1 && inventory.getSlotLimit(9) == 1, "Charging slots retain one item");
        var provider = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        var saved = inventory.serializeNBT(provider);
        var loaded = new EnergyItemInventory(() -> {});
        loaded.deserializeNBT(provider, saved);
        check(!loaded.isEmpty(), "Loading charging slots restores the occupied inventory mask");
        check(loaded.getStackInSlot(0).is(Items.STICK) && loaded.getStackInSlot(9).is(Items.BLAZE_ROD),
                "Both charging rows survive serialization");
        var target = new ChestBlockEntity(BlockPos.ZERO, Blocks.CHEST.defaultBlockState());
        var attached = new AttachedEnergyInventory(target, () -> storage, () -> true);
        attached.inventory().setStackInSlot(0, new ItemStack(Items.STICK));
        attached.inventory().setStackInSlot(9, new ItemStack(Items.BLAZE_ROD));
        var promoted = new EnergyItemInventory(() -> {}, stack -> new EnergyStorage(1000));
        attached.mergeInto(promoted);
        check(promoted.getStackInSlot(0).is(Items.STICK) && promoted.getStackInSlot(9).is(Items.BLAZE_ROD),
                "Controller promotion keeps charging row direction");
        check(attached.inventory().getStackInSlot(0).isEmpty() && attached.inventory().getStackInSlot(9).isEmpty(),
                "Controller promotion moves each item exactly once");
        check(attached.inventory().isEmpty(), "Moving charging items clears the occupied inventory mask");
        for(int slot = 0; slot < 9; slot++) promoted.setStackInSlot(slot, new ItemStack(Items.STICK));
        attached.inventory().setStackInSlot(0, new ItemStack(Items.STICK));
        attached.mergeInto(promoted);
        check(!attached.inventory().getStackInSlot(0).isEmpty(), "Full controllers leave overflow safely on the original member");
    }

    private static final class Adapter implements FluidSelectionStorage, EnergyItemStorage, ElectricalStorage{
        private final ChestBlockEntity target;
        private final ResourceRouting.Pool pool;
        private final EnergyItemInventory items = new EnergyItemInventory(() -> {});
        private final ConnectorOutputLimits limits = new ConnectorOutputLimits();
        private String fuel = "", pump = "";
        private int changed;
        private Adapter(ChestBlockEntity target, ResourceRouting.Pool pool){ this.target = target; this.pool = pool; }
        @Override public ResourceRouting.Pool localResources(){ return pool; }
        @Override public String fuelFluid(){ return fuel; }
        @Override public String pumpFluid(){ return pump; }
        @Override public void selectFluid(boolean fuel, String id){
            String selected = FluidSelectionStorage.registeredFluid(id);
            if(fuel) this.fuel = selected;
            else pump = selected;
        }
        @Override public EnergyItemInventory chargingItems(){ return items; }
        @Override public com.rieno.gadgetsandgizmos.lib.power.LongEnergyStorage electricalStorage(){
            return new CombinedEnergyStorage(List::of);
        }
        @Override public List<ChestBlockEntity> electricalMembers(){ return List.of(target); }
        @Override public ConnectorOutputLimits connectorOutputLimits(){ return limits; }
        @Override public void electricalChanged(){ changed++; }
    }

    private static void check(boolean valid, String message){
        if(!valid) throw new AssertionError(message);
        checks++;
    }
}
