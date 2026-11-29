package com.rieno.gadgetsandgizmos.lib.create;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.rieno.gadgetsandgizmos.lib.inventory.IndependentFluidContainer;
import com.rieno.gadgetsandgizmos.lib.inventory.SharedCapacityFluidTank;
import com.rieno.gadgetsandgizmos.lib.mixin.CreateFluidTankAccess;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.simibubi.create.foundation.fluid.SmartFluidTank;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

// Let ordinary Create fluid tanks hold several fluids in one shared capacity without replacing the block
public final class MultiFluidTanks{
    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        CONSTANTS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    private static final int SWEEP_TICKS = 20;
    private static final List<Predicate<FluidTankBlockEntity>> REQUIRED = new CopyOnWriteArrayList<>();
    private static final Map<Level, List<Stash>> PENDING = new WeakHashMap<>();
    // Addon tanks keep their own storage type, so it is put back when shared storage is switched off
    private static final Map<FluidTankBlockEntity, FluidTank> ORIGINAL = new WeakHashMap<>();
    private MultiFluidTanks(){}

    // Fluids set aside while Create reshapes a multiblock, which only moves one representative fluid
    private record Stash(BlockEntityType<?> type, List<BlockPos> members, int blocks, List<FluidStack> fluids){}

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        FUNCTIONS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Controllers matching any requirement keep multi-fluid storage, including after their multiblock reforms
    public static void require(Predicate<FluidTankBlockEntity> predicate){
        if(predicate == null) throw new IllegalArgumentException("Multi-fluid requirement is missing");
        REQUIRED.add(predicate);
    }

    // Create's single-fluid storage and addon tanks built on it are swapped; independent tanks keep their behaviour
    public static boolean supports(FluidTankBlockEntity tank){
        if(tank == null || tank instanceof IndependentFluidContainer) return false;
        return storage(tank) instanceof SmartFluidTank;
    }

    public static boolean shared(FluidTankBlockEntity tank){
        return tank != null && !(tank instanceof IndependentFluidContainer) && storage(tank) instanceof SharedCapacityFluidTank;
    }

    // Count distinct fluids held by the controller and any member still carrying its own contents
    public static int fluidCount(FluidTankBlockEntity tank){
        if(tank == null) return 0;
        List<FluidStack> seen = new ArrayList<>();
        for(var member : tanks(root(tank))){
            var storage = storage(member);
            if(storage == null) continue;
            for(int idx = 0; idx < storage.getTanks(); idx++){
                var stack = storage.getFluidInTank(idx);
                if(!stack.isEmpty() && seen.stream().noneMatch(val -> FluidStack.isSameFluidSameComponents(val, stack))) seen.add(stack);
            }
        }
        return seen.size();
    }

    // Swap the controller to shared-capacity storage, keeping its fluid and capacity
    public static boolean enable(FluidTankBlockEntity tank){
        var root = root(tank);
        if(shared(root)) return true;
        if(!supports(root)) return false;
        var access = (CreateFluidTankAccess)root;
        var prev = access.gadgetsngizmos$tankInventory();
        var next = new SharedCapacityFluidTank(prev.getCapacity(), access::gadgetsngizmos$onFluidStackChanged);
        if(prev.getClass() != SmartFluidTank.class) synchronized(ORIGINAL){ ORIGINAL.put(root, prev); }
        access.gadgetsngizmos$setTankInventory(next);
        if(!prev.getFluid().isEmpty()) next.restore(prev.getFluid().copy());
        refresh(root);
        return true;
    }

    // Restore Create's single-fluid storage on every member; refused while more than one fluid is stored
    public static boolean disable(FluidTankBlockEntity tank){
        var root = root(tank);
        if(fluidCount(root) > 1) return false;
        boolean changed = false;
        for(var member : tanks(root)){
            if(!shared(member)) continue;
            var access = (CreateFluidTankAccess)member;
            var prev = access.gadgetsngizmos$tankInventory();
            var fluid = prev.getFluid().copy();
            var next = restored(member, prev.getCapacity());
            access.gadgetsngizmos$setTankInventory(next);
            next.setFluid(fluid);
            changed = true;
        }
        if(changed) refresh(root);
        return true;
    }

    // Draw shared contents as layers only when Create would show the fluid through open windows
    public static boolean layered(FluidTankBlockEntity tank){
        return tank != null && shared(tank) && tank.isController() && Boolean.TRUE.equals(tank.getExtraData())
                && !tank.boiler.isActive() && tank.getTankInventory().getTanks() > 1;
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                     CREATE HOOKS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Called by the library's tank mixin; the saved storage format selects the storage type on both sides
    public static void beforeRead(FluidTankBlockEntity tank, CompoundTag tag){
        if(tank instanceof IndependentFluidContainer || !tag.contains("TankContent", Tag.TAG_COMPOUND)) return;
        boolean multi = tag.getCompound("TankContent").contains("Fluids", Tag.TAG_LIST);
        var access = (CreateFluidTankAccess)tank;
        var storage = access.gadgetsngizmos$tankInventory();
        if(storage == null || multi == storage instanceof SharedCapacityFluidTank) return;
        if(multi && !(storage instanceof SmartFluidTank)) return;
        if(multi && storage.getClass() != SmartFluidTank.class) synchronized(ORIGINAL){ ORIGINAL.put(tank, storage); }
        FluidTank next = multi
                ? new SharedCapacityFluidTank(storage.getCapacity(), access::gadgetsngizmos$onFluidStackChanged)
                : restored(tank, storage.getCapacity());
        access.gadgetsngizmos$setTankInventory(next);
        // Addon tanks hand out this field without rebuilding it, so point it at the new storage instead of clearing it
        if(access.gadgetsngizmos$fluidCapability() == storage) access.gadgetsngizmos$setFluidCapability(next);
    }

    // Called by the library's tank mixin before Create resizes a controller back to one block
    public static void beforeRemoveController(FluidTankBlockEntity tank){
        var level = tank.getLevel();
        if(level == null || level.isClientSide || !shared(tank)) return;
        var storage = storage(tank);
        if(storage.getTanks() <= 1) return;
        List<FluidStack> extras = new ArrayList<>();
        for(int idx = storage.getTanks() - 1; idx >= 1; idx--){
            var stack = storage.getFluidInTank(idx).copy();
            if(stack.isEmpty()) continue;
            var drained = storage.drain(stack, IFluidHandler.FluidAction.EXECUTE);
            if(!drained.isEmpty()) extras.add(drained);
        }
        if(extras.isEmpty()) return;
        var members = tank.isController() ? CreateStorageContainers.members(tank).stream().map(member -> member.getBlockPos().immutable()).toList()
                : List.of(tank.getBlockPos().immutable());
        int blocks = tank.isController() ? Math.max(1, tank.getWidth() * tank.getWidth() * tank.getHeight()) : 1;
        synchronized(PENDING){ PENDING.computeIfAbsent(level, key -> new ArrayList<>()).add(new Stash(tank.getType(), members, blocks, extras)); }
    }

    // Called by the library's tank mixin and after Create finishes forming or splitting a multiblock
    public static void tick(FluidTankBlockEntity tank){
        var level = tank.getLevel();
        if(level == null || level.isClientSide) return;
        flush(level);
        if(!tank.isController() || tank instanceof IndependentFluidContainer) return;
        boolean required = !REQUIRED.isEmpty() && REQUIRED.stream().anyMatch(test -> test.test(tank));
        if(required && !shared(tank)) enable(tank);
        if(shared(tank) && Math.floorMod(level.getGameTime() + tank.getBlockPos().asLong(), SWEEP_TICKS) == 0) sweep(tank);
    }

    // Return stashed fluids to the tanks that now own the surviving blocks
    public static void flush(Level level){
        List<Stash> stashes;
        synchronized(PENDING){
            stashes = PENDING.remove(level);
        }
        if(stashes == null) return;
        for(var stash : stashes){
            List<FluidTankBlockEntity> survivors = new ArrayList<>();
            for(var pos : stash.members()){
                if(!level.isLoaded(pos)) continue;
                if(level.getBlockEntity(pos) instanceof FluidTankBlockEntity member && !member.isRemoved()
                        && member.getType() == stash.type()) survivors.add(member);
            }
            if(survivors.isEmpty()) continue;
            double share = Math.min(1D, survivors.size() / (double)stash.blocks());
            var roots = new LinkedHashSet<FluidTankBlockEntity>();
            for(var member : survivors) roots.add(root(member));
            for(var fluid : stash.fluids()){
                int remaining = (int)Math.floor(fluid.getAmount() * share);
                for(var root : roots){
                    if(remaining <= 0) break;
                    if(!enable(root)) continue;
                    remaining -= root.getTankInventory().fill(fluid.copyWithAmount(remaining), IFluidHandler.FluidAction.EXECUTE);
                }
            }
        }
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        HELPERS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    private static FluidTank storage(FluidTankBlockEntity tank){ return ((CreateFluidTankAccess)tank).gadgetsngizmos$tankInventory(); }

    // Give a tank back the storage it was built with, or Create's default storage when that is unknown
    private static FluidTank restored(FluidTankBlockEntity tank, int capacity){
        FluidTank original;
        synchronized(ORIGINAL){ original = ORIGINAL.remove(tank); }
        if(original == null) return new SmartFluidTank(capacity, ((CreateFluidTankAccess)tank)::gadgetsngizmos$onFluidStackChanged);
        original.setCapacity(capacity);
        original.setFluid(FluidStack.EMPTY);
        return original;
    }

    private static FluidTankBlockEntity root(FluidTankBlockEntity tank){
        var root = tank.getControllerBE();
        return root == null ? tank : root;
    }

    private static List<FluidTankBlockEntity> tanks(FluidTankBlockEntity root){
        List<FluidTankBlockEntity> res = new ArrayList<>();
        for(var member : CreateStorageContainers.members(root)) if(member instanceof FluidTankBlockEntity tank) res.add(tank);
        return res;
    }

    // Move contents left in members after Create merged only their representative fluid
    private static void sweep(FluidTankBlockEntity root){
        var target = root.getTankInventory();
        for(var member : tanks(root)){
            if(member == root) continue;
            var storage = storage(member);
            if(storage == null || storage.isEmpty()) continue;
            for(int idx = storage.getTanks() - 1; idx >= 0; idx--){
                var stack = storage.getFluidInTank(idx).copy();
                if(stack.isEmpty()) continue;
                int accepted = target.fill(stack, IFluidHandler.FluidAction.SIMULATE);
                if(accepted <= 0) continue;
                var drained = storage.drain(stack.copyWithAmount(accepted), IFluidHandler.FluidAction.EXECUTE);
                target.fill(drained, IFluidHandler.FluidAction.EXECUTE);
            }
            member.setChanged();
        }
    }

    // Rebuild every member's cached capability around the controller's current storage and resend it.
    // Addon tanks such as Propulsion's hand out the cached field as is, so it is never left empty for a lazy rebuild
    private static void refresh(FluidTankBlockEntity root){
        for(var member : tanks(root)) ((CreateFluidTankAccess)member).gadgetsngizmos$refreshCapability();
        root.setChanged();
        root.sendDataImmediately();
    }
}
