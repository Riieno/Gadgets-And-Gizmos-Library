package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// Exercise real coolant buffers and cluster capabilities without a renderer or live world
public final class ComputeCoolantChecks{
    private static int checks;
    public static void main(String[] args){
        net.neoforged.fml.loading.LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        BuiltInRegistries.FLUID.bindTags(Map.of(net.minecraft.tags.FluidTags.WATER,
                List.of(Fluids.WATER.builtInRegistryHolder(), Fluids.FLOWING_WATER.builtInRegistryHolder())));
        processing(); clusters(); loops(); persistence();
        System.out.println("Compute coolant checks passed: " + checks + " assertions");
    }
    private static FluidStack water(int amount){ return new FluidStack(Fluids.WATER, amount); }
    private static void processing(){
        var module = new Module(); var flow = new ComputeCoolantFlow(module, () -> List.of(module)); var state = module.thermalState();
        check(flow.getTanks() == 2 && flow.getTankCapacity(0) == 4000 && flow.getTankCapacity(1) == 4000, "The capability describes separate inlet and outlet buffers");
        check(flow.isFluidValid(0, water(1)) && !flow.isFluidValid(1, water(1)) && !flow.isFluidValid(0, new FluidStack(Fluids.LAVA, 1)), "Only water enters the inlet and the outlet is extraction-only");
        check(flow.fill(new FluidStack(Fluids.LAVA, 1000), FluidAction.EXECUTE) == 0, "Non-water fluids cannot enter coolant storage");
        check(flow.fill(water(1000), FluidAction.SIMULATE) == 1000 && state.coolantStored() == 0, "Simulated input cannot create water");
        check(flow.fill(water(1000), FluidAction.EXECUTE) == 1000, "Pumps fill fresh coolant");
        check(flow.drain(1000, FluidAction.SIMULATE).isEmpty() && flow.drain(water(1000), FluidAction.EXECUTE).isEmpty(), "Output pumps cannot bypass cooling by draining fresh water");
        var inspected = flow.getFluidInTank(0); inspected.setAmount(1);
        check(state.coolant().getFluidAmount() == 1000, "Capability inspection cannot mutate stored fluid");
        check(state.processCoolant() == 1000 && state.coolant().isEmpty() && state.coolantOutlet().getFluidAmount() == 1000, "Cooling credits fresh water once and retains its output");
        check(state.processCoolant() == 0, "Retained output cannot receive cooling credit again");
        check(flow.drain(600, FluidAction.SIMULATE).getAmount() == 600 && state.coolantStored() == 1000, "Simulated output leaves the real buffer intact");
        check(flow.drain(water(600), FluidAction.EXECUTE).getAmount() == 600 && flow.drain(Integer.MAX_VALUE, FluidAction.EXECUTE).getAmount() == 400, "Both extraction forms honor available output");
        check(flow.drain(0, FluidAction.EXECUTE).isEmpty() && flow.drain(-1, FluidAction.EXECUTE).isEmpty(), "Invalid drain amounts produce no water");
        for(int tick = 0; tick < 200; tick++){
            check(flow.fill(water(1000), FluidAction.EXECUTE) == 1000 && state.processCoolant() == 1000,
                    "Input-only cooling retains its throughput after the optional output buffer fills");
        }
        check(state.coolantOutlet().getFluidAmount() == 4000 && state.coolant().isEmpty(), "Unextracted water remains bounded without backing up ordinary cooling");
        state.synchronize(103, true);
        check(flow.fill(water(200), FluidAction.EXECUTE) == 200 && state.processCoolant() == 200 && flow.drain(100, FluidAction.EXECUTE).getAmount() == 100,
                "Coolant circulation and shutdown recovery remain available without CPU execution");
    }
    private static void clusters(){
        var first = new Module(); var second = new Module(); var members = new ArrayList<>(List.of(first, second));
        var input = new ComputeCoolantFlow(first, () -> members); var output = new ComputeCoolantFlow(second, () -> members);
        check(input.fill(water(9000), FluidAction.SIMULATE) == 8000 && first.state.coolantStored() + second.state.coolantStored() == 0, "Cluster simulations sum real inlet space without mutating buffers");
        check(input.fill(water(6000), FluidAction.EXECUTE) == 6000, "One connection can fill multiple physical modules");
        check(first.state.processCoolant() + second.state.processCoolant() == 6000, "Cluster cooling counts the actual total input once");
        check(output.drain(6000, FluidAction.SIMULATE).getAmount() == 6000 && output.drain(6000, FluidAction.EXECUTE).getAmount() == 6000,
                "A different module can pump the entire cluster's processed output");
        first.state.coolantOutlet().fill(water(800), FluidAction.EXECUTE); second.state.coolantOutlet().fill(water(400), FluidAction.EXECUTE);
        var marked = water(1); marked.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("other coolant"));
        check(output.drain(marked, FluidAction.EXECUTE).isEmpty(), "Typed extraction preserves fluid components");
        members.remove(first);
        check(output.drain(1200, FluidAction.EXECUTE).getAmount() == 400 && first.state.coolantOutlet().getFluidAmount() == 800, "Detached modules retain their own water and leave the shared capability immediately");
        second.state.coolantOutlet().fill(water(100), FluidAction.EXECUTE); second.enabled = false;
        check(output.getTanks() == 0 && output.fill(water(100), FluidAction.EXECUTE) == 0 && output.drain(100, FluidAction.EXECUTE).isEmpty(),
                "An unavailable entry module cannot route through a cached cluster handle");
        second.enabled = true; members.add(first); first.enabled = false;
        check(output.drain(1000, FluidAction.EXECUTE).getAmount() == 100 && first.state.coolantOutlet().getFluidAmount() == 800,
                "Unavailable members cannot leak water through another module");
        check(output.getFluidInTank(-1).isEmpty() && output.getTankCapacity(99) == 0 && !output.isFluidValid(99, water(1)), "Invalid tank indices remain harmless");
    }
    private static void loops(){
        var a = new Module(); var b = new Module(); var fa = new ComputeCoolantFlow(a, () -> List.of(a)); var fb = new ComputeCoolantFlow(b, () -> List.of(b));
        fa.fill(water(1000), FluidAction.EXECUTE);
        for(int tick = 0; tick < 500; tick++){
            check(a.state.processCoolant() == 1000, "The first cluster cools each circulating pass");
            var toB = fa.drain(1000, FluidAction.EXECUTE);
            check(fb.fill(toB, FluidAction.EXECUTE) == 1000 && b.state.processCoolant() == 1000, "The second cluster accepts and cools the returned water");
            check(fa.fill(fb.drain(1000, FluidAction.EXECUTE), FluidAction.EXECUTE) == 1000, "Output pumps complete the loop without a new water source");
        }
        check(a.state.coolantStored() + b.state.coolantStored() == 1000, "Balanced closed loops conserve their water over repeated passes");
    }
    private static void persistence(){
        var registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY); var state = new ComputeThermalState();
        state.coolant().fill(water(900), FluidAction.EXECUTE); state.processCoolant(); state.coolant().fill(water(300), FluidAction.EXECUTE);
        var tag = state.save(registries); var loaded = new ComputeThermalState(); loaded.load(tag, registries);
        check(loaded.coolant().getFluidAmount() == 300 && loaded.coolantOutlet().getFluidAmount() == 900, "Input and processed output persist independently");
        check(loaded.processCoolant() == 300 && loaded.processCoolant() == 0 && loaded.coolantOutlet().getFluidAmount() == 1200, "Reloading cannot re-credit water already used for cooling");
        var legacy = new CompoundTag(); legacy.put("Coolant", state.coolant().writeToNBT(registries, new CompoundTag()));
        loaded.load(legacy, registries);
        check(loaded.coolant().getFluidAmount() == 300 && loaded.coolantOutlet().isEmpty(), "Older thermal saves retain their input and start with an empty outlet");
    }
    private static final class Module implements ComputeOverclocking.Source{
        private final ComputeThermalState state = new ComputeThermalState(); private boolean enabled = true;
        @Override public boolean enabled(){ return enabled; }
        public ComputeThermalState thermalState(){ return state; }
        public ComputeOverclocking.Settings overclockSettings(){ return new ComputeOverclocking.Settings(true, 10, 5, 1.25, .1, .0005); }
        public void thermalChanged(){}
        public net.neoforged.neoforge.items.IItemHandler inventory(){ return new net.neoforged.neoforge.items.ItemStackHandler(0); }
        public com.rieno.gadgetsandgizmos.lib.multiblock.ConnectedBlockGroup multiblock(){ return new com.rieno.gadgetsandgizmos.lib.multiblock.ConnectedBlockGroup(List.of(BlockPos.ZERO), BlockPos.ZERO, BlockPos.ZERO, true); }
        public List<ItemStack> contentsDrops(){ return List.of(); }
        public boolean interact(net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand, net.minecraft.world.phys.BlockHitResult hit){ return false; }
    }
    private static void check(boolean valid, String message){ if(!valid) throw new AssertionError(message); checks++; }
}
