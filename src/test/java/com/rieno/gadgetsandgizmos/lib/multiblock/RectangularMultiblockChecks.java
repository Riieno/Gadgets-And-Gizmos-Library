package com.rieno.gadgetsandgizmos.lib.multiblock;

import com.rieno.gadgetsandgizmos.lib.inventory.CombinedFluidTank;
import com.rieno.gadgetsandgizmos.lib.inventory.RoutedItemHandler;
import com.rieno.gadgetsandgizmos.lib.inventory.SharedCapacityFluidTank;
import com.rieno.gadgetsandgizmos.lib.power.CombinedEnergyStorage;
import com.rieno.gadgetsandgizmos.lib.power.IntegerEnergyStorageView;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.items.ItemStackHandler;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicReference;

// Verify filled geometry and conservation across the resource adapters used by multiblocks.
public final class RectangularMultiblockChecks{
    private static int checks;
    public static void main(String[] args){
        net.neoforged.fml.loading.LoadingModList.of(List.of(),List.of(),List.of(),List.of(),Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        formation();
        changingMembership();
        scaling();
        storedResources();
        routedInventory();
        legacyFluid();
        System.out.println("Rectangular multiblock checks passed: " + checks + " assertions");
    }

    private static void formation(){
        var blocks = new HashMap<BlockPos,String>();
        var index = new RectangularGroupIndex<String>(3);
        for(int x=0;x<3;x++) for(int y=0;y<3;y++) for(int z=0;z<3;z++) blocks.put(new BlockPos(x,y,z),"fuel-east");
        index.rebuild(new BlockPos(1,1,1),blocks::get);
        check(index.group(BlockPos.ZERO).size() == 27,"A filled cube forms one 27-member group");
        blocks.remove(new BlockPos(1,1,1));
        index.rebuild(new BlockPos(1,1,1),blocks::get);
        validate(blocks,index);
        check(index.group(new BlockPos(1,1,1)) == null,"A hole cannot remain a member");
        blocks.put(new BlockPos(1,1,1),"fuel-east");
        index.rebuild(new BlockPos(1,1,1),blocks::get);
        check(index.group(BlockPos.ZERO).size() == 27,"Refilling the hole restores the cube");
        blocks.remove(BlockPos.ZERO);
        index.rebuild(BlockPos.ZERO,blocks::get);
        validate(blocks,index);
        check(index.group(BlockPos.ZERO) == null,"Removing the controller retires its membership");
        blocks.put(new BlockPos(3,0,0),"fuel-east");
        blocks.put(new BlockPos(3,1,0),"beam-east");
        blocks.put(new BlockPos(3,2,0),"fuel-west");
        index.rebuild(new BlockPos(2,1,0),blocks::get);
        validate(blocks,index);
        check(!index.group(new BlockPos(3,0,0)).equals(index.group(new BlockPos(3,1,0))),"Fuel and beam groups remain separate");
        check(!index.group(new BlockPos(3,0,0)).equals(index.group(new BlockPos(3,2,0))),"Different facings remain separate");
    }

    private static void changingMembership(){
        var blocks = new HashMap<BlockPos,String>();
        var index = new RectangularGroupIndex<String>(3);
        var random = new Random(123881);
        for(int iteration=0;iteration<500;iteration++){
            var pos = new BlockPos(random.nextInt(7)-3,random.nextInt(5)-2,random.nextInt(5)-2);
            if(random.nextInt(4) == 0) blocks.remove(pos);
            else blocks.put(pos,random.nextBoolean() ? "fuel-east" : "beam-east");
            index.rebuild(pos,blocks::get);
            validate(blocks,index);
        }
        // An unavailable member follows the same null lookup contract as an unloaded chunk.
        for(var pos : List.copyOf(blocks.keySet())){
            blocks.remove(pos);
            index.rebuild(pos,blocks::get);
            check(index.group(pos) == null,"Unloading a member removes its stale membership");
            validate(blocks,index);
        }
    }

    private static void validate(Map<BlockPos,String> blocks, RectangularGroupIndex<String> index){
        var visited = new HashSet<RectangularGroupIndex.Group<String>>();
        for(var entry : blocks.entrySet()){
            var group = index.group(entry.getKey());
            check(group != null && group.key().equals(entry.getValue()),"Every loaded block belongs to its compatible family");
            if(!visited.add(group)) continue;
            check(group.sizeX() <= 3 && group.sizeY() <= 3 && group.sizeZ() <= 3,"Every dimension respects the limit");
            check(group.size() == group.sizeX()*group.sizeY()*group.sizeZ(),"Every group is a filled rectangular shape");
            for(int x=0;x<group.sizeX();x++) for(int y=0;y<group.sizeY();y++) for(int z=0;z<group.sizeZ();z++){
                var pos = group.origin().offset(x,y,z);
                check(group.key().equals(blocks.get(pos)) && index.group(pos) == group && group.members().contains(pos),
                        "Geometry contains no holes, overlaps or stale group references");
            }
        }
    }

    private static void scaling(){
        for(int count=1;count<=27;count++){
            check(MultiblockScale.total(1500,count) == 1500D*count,"Force and fluid budgets scale linearly");
            check(MultiblockScale.boundedTotal(20000,count) == 20000*count,"FE budgets scale linearly");
        }
        check(MultiblockScale.boundedTotal(Integer.MAX_VALUE,27) == Integer.MAX_VALUE,"FE budgets cannot wrap negative");
        check(MultiblockScale.total(Double.MAX_VALUE,27) == Double.MAX_VALUE,"Large force budgets remain finite");
        check(MultiblockScale.linearSize(1) == 1 && Math.abs(MultiblockScale.linearSize(27)-3) < 1E-10,
                "Visual reach increases with the assembled linear size");
    }

    private static void storedResources(){
        var first = new EnergyStorage(10000);
        var second = new EnergyStorage(10000);
        first.receiveEnergy(7000,false); second.receiveEnergy(6000,false);
        var energyMembers = new AtomicReference<>(List.of(CombinedEnergyStorage.adapt(first),CombinedEnergyStorage.adapt(second)));
        var energy = new IntegerEnergyStorageView(CombinedEnergyStorage.indexed(energyMembers::get));
        int cost = MultiblockScale.boundedTotal(2000,2);
        check(energy.getMaxEnergyStored() == 20000 && energy.extractEnergy(cost,true) == cost && energy.getEnergyStored() == 13000,
                "Shared capacity includes every physical cell and simulation is read only");
        energy.extractEnergy(cost,false);
        check(first.getEnergyStored()+second.getEnergyStored() == 9000,"An aggregate tick charges the exact member budget");
        energyMembers.set(List.of(CombinedEnergyStorage.adapt(second)));
        check(energy.getEnergyStored() == second.getEnergyStored() && first.getEnergyStored()+second.getEnergyStored() == 9000,
                "Splitting FE storage keeps physical contents without cloning or destroying energy");
        var a = new SharedCapacityFluidTank(16000,stack -> {});
        var b = new SharedCapacityFluidTank(16000,stack -> {});
        a.fill(new FluidStack(Fluids.WATER,1000),FluidAction.EXECUTE);
        b.fill(new FluidStack(Fluids.WATER,2000),FluidAction.EXECUTE);
        var fluidMembers = new AtomicReference<>(List.of(a,b));
        var fluid = new CombinedFluidTank(fluidMembers::get);
        check(fluid.getCapacity() == 32000 && fluid.drain(400,FluidAction.SIMULATE).getAmount() == 400 && fluid.getFluidAmount() == 3000,
                "Fluid simulation reads the shared pool without moving contents");
        fluid.drain(400,FluidAction.EXECUTE);
        fluidMembers.set(List.of(b));
        check(a.getFluidAmount()+b.getFluidAmount() == 2600 && fluid.getFluidAmount() == b.getFluidAmount(),
                "Splitting fluid storage preserves the exact member contents");
    }

    private static void routedInventory(){
        var root = new ItemStackHandler(4);
        var member = new ItemStackHandler(4);
        root.setStackInSlot(0,new ItemStack(Items.STICK));
        member.setStackInSlot(3,new ItemStack(Items.BLAZE_ROD,4));
        var fuelOwner = new AtomicReference<>(member);
        var shared = new RoutedItemHandler(4,slot -> slot == 3 ? fuelOwner.get() : root);
        check(shared.getStackInSlot(0).is(Items.STICK) && shared.getStackInSlot(3).getCount() == 4,"Configuration and fuel slots route to their physical owners");
        check(shared.extractItem(3,2,true).getCount() == 2 && member.getStackInSlot(3).getCount() == 4,"Simulated extraction does not consume fuel");
        shared.extractItem(3,2,false);
        check(member.getStackInSlot(3).getCount() == 2 && root.getStackInSlot(3).isEmpty(),"Fuel extraction consumes only its original stack");
        var menuStack = shared.getStackInSlot(3);
        menuStack.shrink(2);
        check(member.getStackInSlot(3).getCount() == 2,"A menu working copy cannot change routing before its slot is committed");
        shared.setStackInSlot(3,menuStack);
        check(member.getStackInSlot(3).isEmpty(),"Committing an emptied menu stack clears only its physical owner");
        member.setStackInSlot(3,new ItemStack(Items.BLAZE_ROD,2));
        fuelOwner.set(root);
        check(shared.getStackInSlot(3).isEmpty() && member.getStackInSlot(3).getCount() == 2,"Changing slot ownership never copies inventory");
    }

    private static void legacyFluid(){
        var registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        var old = new FluidTank(16000);
        old.fill(new FluidStack(Fluids.WATER,1300),FluidAction.EXECUTE);
        var replacement = new SharedCapacityFluidTank(16000,stack -> {});
        replacement.readFromNBT(registries,old.writeToNBT(registries,new CompoundTag()));
        check(replacement.getFluidAmount() == 1300 && replacement.getFluid().is(Fluids.WATER),"Existing single-tank NBT survives the shared tank migration");
        var restored = new SharedCapacityFluidTank(16000,stack -> {});
        restored.readFromNBT(registries,replacement.writeToNBT(registries,new CompoundTag()));
        check(restored.getFluidAmount() == 1300,"New shared tank contents survive a save and reload");
    }

    private static void check(boolean condition, String message){
        checks++;
        if(!condition) throw new AssertionError(message);
    }
}
