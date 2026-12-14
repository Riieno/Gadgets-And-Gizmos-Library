package com.rieno.gadgetsandgizmos.lib.inventory;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.rieno.gadgetsandgizmos.lib.worker.WorkerContainerAccess;
import com.rieno.gadgetsandgizmos.lib.power.CombinedEnergyStorage;
import com.rieno.gadgetsandgizmos.lib.power.LongEnergyStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.List;

// Keep cached automation capabilities attached to the live, loaded storage network of their entry block
public final class ContainerNetworkAccess implements IItemHandler, IFluidHandler, IEnergyStorage{
    private final BlockEntity entry;
    private final ContainerStorageNetworks.Purpose purpose;
    private final Availability entryAvailability;
    private long tick = Long.MIN_VALUE;
    private long revision = Long.MIN_VALUE;
    private Level routedLevel;
    private BlockPos routedPos;
    private List<Endpoint> endpoints = List.of();
    private List<ItemPort> items = List.of();
    private List<FluidPort> fluids = List.of();
    private List<EnergyPort> energy = List.of();
    private List<LongEnergyStorage> energyMembers = List.of();
    private final LongEnergyStorage energyStorage = CombinedEnergyStorage.indexed(this::activeEnergy);
    private ResourceRouting.Pool combined;
    private int slots;
    private ItemPort lastItem;

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                            FUNCTIONS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    public ContainerNetworkAccess(BlockEntity entry){
        this(entry, ContainerStorageNetworks.Purpose.STORAGE);
    }

    public ContainerNetworkAccess(BlockEntity entry, ContainerStorageNetworks.Purpose purpose){
        this.entry = entry;
        this.purpose = java.util.Objects.requireNonNull(purpose);
        entryAvailability = new Availability(entry);
    }

    // Share exact pooled FE with electrical converters without re-entering automation capabilities
    public LongEnergyStorage energyStorage(){ return energyStorage; }

    // Resolve physical resources for an immediate server-thread transfer, without re-entering network capabilities
    public static ResourceRouting.Pool pool(BlockEntity entry){
        return pool(entry, target -> true);
    }

    // Select physical storage members while excluding bridges or staging buffers from a transfer destination
    public static ResourceRouting.Pool pool(BlockEntity entry, java.util.function.Predicate<? super BlockEntity> include){
        return pool(entry, include, ContainerStorageNetworks.Purpose.STORAGE);
    }

    public static ResourceRouting.Pool pool(BlockEntity entry, ContainerStorageNetworks.Purpose purpose){
        return pool(entry, target -> true, purpose);
    }

    public static ResourceRouting.Pool pool(BlockEntity entry, java.util.function.Predicate<? super BlockEntity> include,
            ContainerStorageNetworks.Purpose purpose){
        List<ResourceRouting.Pool> pools = new ArrayList<>();
        for(BlockEntity target : ContainerStorageNetworks.connected(entry, purpose)){
            if(include.test(target)) pools.add(ResourceRouting.access(target, null));
        }
        return ResourceRouting.combine(pools);
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                            HELPERS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    private boolean refresh(){
        if(entry == null || entry.getLevel() == null) return false;
        Level current = entry.getLevel();
        long time = current.getGameTime();
        long version = ContainerStorageNetworks.revision();
        if(tick == time && revision == version && routedLevel == current
                && entry.getBlockPos().equals(routedPos) && !entry.isRemoved() && !current.isClientSide) return true;
        if(!entryAvailability.available(current, time, version)) return false;
        Routing route = ContainerStorageNetworks.routing(entry, purpose);
        if(route == null) return false;
        endpoints = route.endpoints();
        items = route.items();
        fluids = route.fluids();
        energy = route.energy();
        energyMembers = route.energyMembers();
        combined = null;
        lastItem = null;
        slots = route.slots();
        tick = time;
        revision = version;
        routedLevel = entry.getLevel();
        routedPos = entry.getBlockPos().immutable();
        return true;
    }

    static Routing routing(List<BlockEntity> members){
        List<Endpoint> next = new ArrayList<>();
        List<ItemPort> nextItems = new ArrayList<>();
        List<FluidPort> nextFluids = new ArrayList<>();
        List<EnergyPort> nextEnergy = new ArrayList<>();
        Set<Object> seenItems = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<Object> seenFluids = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<Object> seenEnergy = Collections.newSetFromMap(new IdentityHashMap<>());
        int nextSlots = 0;
        int nextTanks = 0;
        for(BlockEntity target : members){
            var pool = ResourceRouting.access(target, null);
            Availability availability = new Availability(target);
            next.add(new Endpoint(availability, pool));
            for(var handler : pool.items()){
                if(!seenItems.add(handler)) continue;
                int end = (int)Math.min(Integer.MAX_VALUE, (long)nextSlots + handler.getSlots());
                nextItems.add(new ItemPort(availability, handler, nextSlots, end));
                nextSlots = end;
            }
            for(var handler : pool.fluids()){
                if(!seenFluids.add(handler)) continue;
                int end = (int)Math.min(Integer.MAX_VALUE, (long)nextTanks + handler.getTanks());
                nextFluids.add(new FluidPort(availability, handler, nextTanks, end));
                nextTanks = end;
            }
            for(var handler : pool.energy()){
                if(!seenEnergy.add(handler)) continue;
                var storage = target instanceof LongEnergyStorage exact && pool.energy().size() == 1
                        ? exact : CombinedEnergyStorage.adapt(handler);
                nextEnergy.add(new EnergyPort(availability, new AvailableEnergyStorage(availability, storage)));
            }
        }
        return new Routing(List.copyOf(next), List.copyOf(nextItems), List.copyOf(nextFluids), List.copyOf(nextEnergy),
                nextEnergy.stream().map(EnergyPort::storage).toList(), nextSlots, nextTanks);
    }

    private List<LongEnergyStorage> activeEnergy(){
        if(!refresh()) return List.of();
        return energyMembers;
    }

    private ResourceRouting.Pool activePool(){
        if(!refresh()) return ResourceRouting.Pool.EMPTY;
        boolean complete = true;
        for(Endpoint endpoint : endpoints){
            if(!endpoint.availability().available(routedLevel, tick, revision)) complete = false;
        }
        if(complete){
            if(combined == null) combined = ResourceRouting.combine(endpoints.stream().map(Endpoint::pool).toList());
            return combined;
        }
        return ResourceRouting.combine(endpoints.stream().filter(endpoint -> endpoint.availability().available(routedLevel, tick, revision))
                .map(Endpoint::pool).toList());
    }

    private ItemPort item(int slot){
        if(slot < 0 || !refresh() || slot >= slots) return null;
        ItemPort prev = lastItem;
        if(prev != null && slot >= prev.start() && slot < prev.end()){
            return prev.availability().available(routedLevel, tick, revision) ? prev : null;
        }
        int low = 0, high = items.size() - 1;
        while(low <= high){
            int idx = (low + high) >>> 1;
            ItemPort port = items.get(idx);
            if(slot < port.start()) high = idx - 1;
            else if(slot >= port.end()) low = idx + 1;
            else{
                lastItem = port;
                return port.availability().available(routedLevel, tick, revision) ? port : null;
            }
        }
        return null;
    }

    // Index tanks live, because multi-fluid storage grows and shrinks its tank count as fluids come and go.
    // The entry's selected output is listed first so plain pipes take it, while filtered pipes can still find the rest
    private List<FluidSlot> fluidSlots(){
        if(!refresh()) return List.of();
        List<FluidSlot> preferred = new ArrayList<>();
        List<FluidSlot> others = new ArrayList<>();
        for(FluidPort port : fluids){
            if(!port.availability().available(routedLevel, tick, revision)) continue;
            var handler = port.handler();
            for(int idx = 0; idx < handler.getTanks(); idx++){
                var stack = handler.getFluidInTank(idx);
                (stack.isEmpty() || allowsExtraction(stack) ? preferred : others).add(new FluidSlot(handler, idx));
            }
        }
        preferred.addAll(others);
        return preferred;
    }

    private FluidSlot fluid(int tank){
        if(tank < 0) return null;
        var slots = fluidSlots();
        return tank < slots.size() ? slots.get(tank) : null;
    }

    @Override public int getSlots(){ return refresh() ? slots : 0; }
    @Override public ItemStack getStackInSlot(int slot){
        var port = item(slot);
        return port == null ? ItemStack.EMPTY : port.handler().getStackInSlot(slot - port.start());
    }
    @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate){
        var port = item(slot);
        return port == null ? stack : port.handler().insertItem(slot - port.start(), stack, simulate);
    }
    @Override public ItemStack extractItem(int slot, int amount, boolean simulate){
        var port = item(slot);
        return port == null ? ItemStack.EMPTY : port.handler().extractItem(slot - port.start(), amount, simulate);
    }
    @Override public int getSlotLimit(int slot){
        var port = item(slot);
        return port == null ? 0 : port.handler().getSlotLimit(slot - port.start());
    }
    @Override public boolean isItemValid(int slot, ItemStack stack){
        var port = item(slot);
        return port != null && port.handler().isItemValid(slot - port.start(), stack);
    }

    private boolean allowsExtraction(FluidStack stack){
        var policy = FluidExtractionPolicy.find(entry);
        return policy == null || policy.allowsFluidExtraction(stack);
    }

    @Override public int getTanks(){ return fluidSlots().size(); }
    @Override public FluidStack getFluidInTank(int tank){
        var slot = fluid(tank);
        return slot == null ? FluidStack.EMPTY : slot.handler().getFluidInTank(slot.tank());
    }
    @Override public int getTankCapacity(int tank){
        var slot = fluid(tank);
        return slot == null ? 0 : slot.handler().getTankCapacity(slot.tank());
    }
    @Override public boolean isFluidValid(int tank, FluidStack stack){
        var slot = fluid(tank);
        return slot != null && slot.handler().isFluidValid(slot.tank(), stack);
    }
    @Override public int fill(FluidStack stack, FluidAction action){
        return ResourceRouting.insertFluid(activePool(), stack, action.simulate());
    }
    // A request for one exact fluid, such as from a filtered smart pipe, is served whatever the selected output
    @Override public FluidStack drain(FluidStack stack, FluidAction action){
        if(stack.isEmpty()) return FluidStack.EMPTY;
        return ResourceRouting.extractFluid(activePool(), available -> FluidStack.isSameFluidSameComponents(stack, available),
                stack.getAmount(), action.simulate());
    }
    // Unspecified drains prefer the selected output and fall back to any fluid once it runs out
    @Override public FluidStack drain(int amount, FluidAction action){
        var pool = activePool();
        var res = ResourceRouting.extractFluid(pool, this::allowsExtraction, amount, action.simulate());
        if(res.isEmpty() && FluidExtractionPolicy.find(entry) != null) res = ResourceRouting.extractFluid(pool, stack -> true, amount, action.simulate());
        return res;
    }

    @Override public int receiveEnergy(int amount, boolean simulate){ return (int)energyStorage.receiveEnergy(amount, simulate); }
    @Override public int extractEnergy(int amount, boolean simulate){ return (int)energyStorage.extractEnergy(amount, simulate); }
    @Override public int getEnergyStored(){ return (int)Math.min(Integer.MAX_VALUE, energyStorage.getEnergyStored()); }
    @Override public int getMaxEnergyStored(){ return (int)Math.min(Integer.MAX_VALUE, energyStorage.getMaxEnergyStored()); }
    @Override public boolean canExtract(){ return energyStorage.canExtract(); }
    @Override public boolean canReceive(){ return energyStorage.canReceive(); }

    // Reuse positive load checks while removal, movement and chunk unloads invalidate the snapshot
    private static final class Availability{
        private final BlockEntity owner;
        private Level level;
        private BlockPos pos;
        private long tick = Long.MIN_VALUE;
        private long revision = Long.MIN_VALUE;

        private Availability(BlockEntity owner){ this.owner = owner; }

        private boolean available(Level snapshotLevel, long snapshotTick, long snapshotRevision){
            Level current = owner == null ? null : owner.getLevel();
            if(current == null || current.isClientSide || owner.isRemoved()){
                level = null;
                return false;
            }
            BlockPos position = owner.getBlockPos();
            long time = current == snapshotLevel ? snapshotTick : current.getGameTime();
            long version = snapshotRevision;
            if(level == current && tick == time && revision == version && position.equals(pos)) return true;
            level = null;
            if(!WorkerContainerAccess.isLoaded(current, position)) return false;
            level = current;
            pos = position.immutable();
            tick = time;
            revision = version;
            return true;
        }
    }

    // Check only the storage actually queried, including removals or movement within the current tick
    private record AvailableEnergyStorage(Availability availability, LongEnergyStorage storage) implements LongEnergyStorage{
        private boolean available(){
            Level level = availability.owner.getLevel();
            return level != null && availability.available(level, level.getGameTime(), ContainerStorageNetworks.revision());
        }
        @Override public long receiveEnergy(long amount, boolean simulate){ return available() ? storage.receiveEnergy(amount, simulate) : 0; }
        @Override public long extractEnergy(long amount, boolean simulate){ return available() ? storage.extractEnergy(amount, simulate) : 0; }
        @Override public long getEnergyStored(){ return available() ? storage.getEnergyStored() : 0; }
        @Override public long getMaxEnergyStored(){ return available() ? storage.getMaxEnergyStored() : 0; }
        @Override public boolean canExtract(){ return available() && storage.canExtract(); }
        @Override public boolean canReceive(){ return available() && storage.canReceive(); }
    }

    private record Endpoint(Availability availability, ResourceRouting.Pool pool){}
    record Routing(List<Endpoint> endpoints, List<ItemPort> items, List<FluidPort> fluids,
                   List<EnergyPort> energy, List<LongEnergyStorage> energyMembers, int slots, int tanks){}
    private record ItemPort(Availability availability, IItemHandler handler, int start, int end){}
    private record FluidPort(Availability availability, IFluidHandler handler, int start, int end){}
    private record FluidSlot(IFluidHandler handler, int tank){}
    private record EnergyPort(Availability availability, LongEnergyStorage storage){}
}
