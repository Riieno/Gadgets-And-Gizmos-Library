package com.rieno.gadgetsandgizmos.lib.shipping;

import com.rieno.gadgetsandgizmos.lib.compat.simulated.SimulatedDockingApi;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

import java.util.List;
import java.util.Map;
import java.util.Optional;

// Reproduce native redstone refreshes after a named docking movement has completed
public final class DockingPowerChecks{
    private static int checks;
    public static void main(String[] args) throws Exception{
        net.neoforged.fml.loading.LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        net.minecraft.SharedConstants.tryDetectVersion(); net.minecraft.server.Bootstrap.bootStrap();
        var endpoint = new Endpoint();
        BlockGetter world = new BlockGetter(){
            @Override public BlockState getBlockState(BlockPos pos){ return Blocks.CHEST.defaultBlockState(); }
            @Override public BlockEntity getBlockEntity(BlockPos pos){ return pos.equals(BlockPos.ZERO) ? endpoint : null; }
            @Override public FluidState getFluidState(BlockPos pos){ return getBlockState(pos).getFluidState(); }
            @Override public int getHeight(){ return 384; }
            @Override public int getMinBuildHeight(){ return -64; }
        };
        check(!SimulatedDockingApi.effectivePower(world, BlockPos.ZERO, false), "Unmanaged connectors retain normal unpowered behaviour");
        check(SimulatedDockingApi.effectivePower(world, BlockPos.ZERO, true), "Native redstone still powers unmanaged connectors");
        endpoint.dockingAutomationPowered(true);
        check(SimulatedDockingApi.effectivePower(world, BlockPos.ZERO, false), "Automation retains power without external redstone");
        check(!SimulatedDockingApi.effectivePower(world, BlockPos.ZERO.above(), false), "Retained power applies only to its own connector");
        endpoint.dockingAutomationPowered(false);
        check(!SimulatedDockingApi.effectivePower(world, BlockPos.ZERO, false), "Explicit disengagement releases automation power");
        check(SimulatedDockingApi.effectivePower(world, BlockPos.ZERO, true), "Releasing automation restores native redstone control");

        var host = new NamedDockingOperation.Host<String>(){
            private boolean locked;
            @Override public Optional<String> resolve(String name){ return Optional.of(name); }
            @Override public boolean valid(String target){ return true; }
            @Override public NamedDockingOperation.Reservation reserve(String target, boolean committed){ return NamedDockingOperation.Reservation.GRANTED; }
            @Override public boolean navigate(String target){ return true; }
            @Override public boolean approachReached(String target){ return true; }
            @Override public boolean dock(String target){ endpoint.dockingAutomationPowered(true); locked = true; return true; }
            @Override public boolean locked(String target){
                // The native connector releases its joint when a redstone refresh removes power
                if(!SimulatedDockingApi.effectivePower(world, BlockPos.ZERO, false)) locked = false;
                return locked;
            }
            @Override public void stopMovement(){}
            @Override public void release(String target, boolean disconnect){ if(disconnect){ endpoint.dockingAutomationPowered(false); locked = false; } }
        };
        var operation = new NamedDockingOperation<>(host, 100);
        check(operation.start("Home"), "Named docking starts with a valid berth");
        operation.tick(0);
        check(operation.complete(), "The native lock completes Dock at");
        for(int tick = 1; tick <= 200; tick++) operation.tick(tick);
        check(operation.complete() && endpoint.dockingAutomationPowered(), "Dock at stays locked for subsequent ticks after movement stops");
        operation.cancel();
        check(endpoint.dockingAutomationPowered(), "Cancelling completed motion leaves the retained physical berth intact");
        endpoint.dockingAutomationPowered(false);
        check(!host.locked("Home"), "An explicit departure can still release the connector");

        hook("dev/simulated_team/simulated/content/blocks/docking_connector/DockingConnectorBlock", "neighborChanged", "SimulatedDockingPowerBlockMixin");
        hook("dev/simulated_team/simulated/content/blocks/docking_connector/DockingConnectorBlockEntity", "updateSignal", "SimulatedDockingPowerMixin");
        System.out.println("Docking power checks passed: " + checks + " assertions");
    }

    private static void hook(String target, String method, String mixin) throws Exception{
        var nativeType = type(target);
        var nativeMethod = nativeType.methods.stream().filter(candidate -> candidate.name.equals(method)).findFirst().orElseThrow();
        int matches = 0;
        for(var instruction : nativeMethod.instructions){
            if(instruction instanceof MethodInsnNode call && call.owner.equals("net/minecraft/world/level/Level")
                    && call.name.equals("hasNeighborSignal") && call.desc.equals("(Lnet/minecraft/core/BlockPos;)Z")) matches++;
        }
        check(matches > 0, "The installed native " + method + " has the exact power-query target used by the mixin");
        var adapter = type("com/rieno/gadgetsandgizmos/lib/mixin/" + mixin);
        var wrapper = adapter.methods.stream().filter(candidate -> candidate.name.equals("gadgetsngizmos$retainPower")).findFirst().orElseThrow();
        var annotations = new java.util.ArrayList<org.objectweb.asm.tree.AnnotationNode>();
        if(wrapper.invisibleAnnotations != null) annotations.addAll(wrapper.invisibleAnnotations);
        if(wrapper.visibleAnnotations != null) annotations.addAll(wrapper.visibleAnnotations);
        check(annotations.stream().anyMatch(annotation -> annotation.desc.endsWith("/WrapOperation;")),
                "Native power override uses a composable call wrapper");
        boolean delegates = false;
        for(var instruction : wrapper.instructions) if(instruction instanceof MethodInsnNode call && call.owner.equals(
                "com/rieno/gadgetsandgizmos/lib/compat/simulated/SimulatedDockingApi") && call.name.equals("effectivePower")) delegates = true;
        check(delegates, "Both native power-refresh paths use the shared retained-power API");
    }
    private static ClassNode type(String name) throws Exception{
        try(var stream = DockingPowerChecks.class.getClassLoader().getResourceAsStream(name + ".class")){
            if(stream == null) throw new AssertionError("Missing check class " + name);
            var node = new ClassNode(); new ClassReader(stream).accept(node, 0); return node;
        }
    }
    private static final class Endpoint extends ChestBlockEntity implements SimulatedDockingApi.PowerControl{
        private boolean powered;
        private Endpoint(){ super(BlockPos.ZERO, Blocks.CHEST.defaultBlockState()); }
        @Override public boolean dockingAutomationPowered(){ return powered; }
        @Override public void dockingAutomationPowered(boolean powered){ this.powered = powered; }
    }
    private static void check(boolean valid, String message){ if(!valid) throw new AssertionError(message); checks++; }
}
