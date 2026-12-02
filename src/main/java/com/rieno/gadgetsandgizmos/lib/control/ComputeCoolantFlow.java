package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

// Share fresh-water inlets and processed-water outlets across unique live cluster members
public final class ComputeCoolantFlow implements IFluidHandler{
    private final ComputeOverclocking.Source owner;
    private final Supplier<? extends List<? extends ComputeOverclocking.Source>> modules;

    public ComputeCoolantFlow(ComputeOverclocking.Source owner, Supplier<? extends List<? extends ComputeOverclocking.Source>> modules){
        this.owner = Objects.requireNonNull(owner);
        this.modules = Objects.requireNonNull(modules);
    }

    @Override public int getTanks(){ return available(owner) ? modules.get().size() * 2 : 0; }

    private ComputeThermalState state(int tank){
        if(!available(owner)) return null;
        var members = modules.get();
        if(tank < 0 || tank / 2 >= members.size()) return null;
        var member = members.get(tank / 2);
        return available(member) ? member.thermalState() : null;
    }

    private static boolean available(ComputeOverclocking.Source member){
        if(!member.enabled()) return false;
        if(!(member instanceof BlockEntity block)) return true;
        var level = block.getLevel();
        return level != null && !block.isRemoved() && level.isLoaded(block.getBlockPos())
                && UpgradeModuleConnections.find(level, block.getBlockPos()) == member;
    }

    @Override public FluidStack getFluidInTank(int tank){
        var state = state(tank);
        return state == null ? FluidStack.EMPTY : ((tank & 1) == 0 ? state.coolant() : state.coolantOutlet()).getFluid().copy();
    }

    @Override public int getTankCapacity(int tank){
        var state = state(tank);
        return state == null ? 0 : ((tank & 1) == 0 ? state.coolant() : state.coolantOutlet()).getCapacity();
    }

    @Override public boolean isFluidValid(int tank, FluidStack stack){
        var state = state(tank);
        return state != null && (tank & 1) == 0 && state.coolant().isFluidValid(0, stack);
    }

    @Override public int fill(FluidStack stack, FluidAction action){
        if(stack.isEmpty() || !available(owner)) return 0;
        int remaining = stack.getAmount();
        for(var member : modules.get()){
            if(!available(member)) continue;
            remaining -= member.thermalState().coolant().fill(stack.copyWithAmount(remaining), action);
            if(remaining == 0) break;
        }
        return stack.getAmount() - remaining;
    }

    @Override public FluidStack drain(FluidStack stack, FluidAction action){
        return stack.isEmpty() ? FluidStack.EMPTY : drain(stack, stack.getAmount(), action);
    }

    @Override public FluidStack drain(int amount, FluidAction action){
        return amount <= 0 ? FluidStack.EMPTY : drain(null, amount, action);
    }

    private FluidStack drain(FluidStack fluid, int amount, FluidAction action){
        if(!available(owner)) return FluidStack.EMPTY;
        FluidStack result = FluidStack.EMPTY;
        int remaining = amount;
        for(var member : modules.get()){
            if(!available(member)) continue;
            var outlet = member.thermalState().coolantOutlet();
            var drained = fluid == null ? outlet.drain(remaining, action) : outlet.drain(fluid.copyWithAmount(remaining), action);
            if(drained.isEmpty()) continue;
            if(result.isEmpty()){ result = drained; fluid = drained; }
            else result.grow(drained.getAmount());
            remaining -= drained.getAmount();
            if(remaining == 0) break;
        }
        return result;
    }
}
