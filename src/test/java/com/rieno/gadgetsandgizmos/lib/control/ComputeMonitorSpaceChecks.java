package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

// Exercise real block shapes at the slab's boundaries, including planes and roofs above half modules
public final class ComputeMonitorSpaceChecks{
    private static int checks;
    public static void main(String[] args){
        net.neoforged.fml.loading.LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        ((net.minecraft.core.MappedRegistry<Block>)BuiltInRegistries.BLOCK).unfreeze();
        var half = register("monitor_half", new Mount(8, Direction.UP));
        var full = register("monitor_full", new Mount(16, Direction.UP));
        var sideways = register("monitor_side", new Mount(8, Direction.NORTH));
        var plane = register("monitor_plane", new Plane());
        BuiltInRegistries.BLOCK.freeze();
        var world = new Grid();
        var pos = new BlockPos(-4, 7, 11);
        world.states.put(pos, half.defaultBlockState());
        world.states.put(pos.above(), Blocks.STONE.defaultBlockState());
        check(exposed(world, pos), "A roof above a half module does not occupy its upper-half display space");
        check(ComputeClusterMonitor.exposed(world, pos, half.defaultBlockState(), pos::equals),
                "Half modules never inspect or load the separate block cell above their display");
        world.states.put(pos, full.defaultBlockState());
        check(!exposed(world, pos), "A full block inside the display volume hides it");
        world.states.put(pos.above(), Blocks.STONE_SLAB.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP));
        check(exposed(world, pos), "A top slab touches the display boundary without overlapping it");
        world.states.put(pos.above(), Blocks.STONE_SLAB.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, SlabType.BOTTOM));
        check(!exposed(world, pos), "A bottom slab occupies the simulated display space");
        world.states.put(pos.above(), plane.defaultBlockState());
        check(exposed(world, pos), "Linker surfaces never suppress a monitor, even if their outline is nonempty");
        world.states.remove(pos.above());
        world.states.put(pos.above(2), Blocks.STONE.defaultBlockState());
        check(exposed(world, pos), "A block above the rendered display itself does not hide it");
        check(!ComputeClusterMonitor.exposed(world, pos, full.defaultBlockState(), pos::equals),
                "Unavailable space is handled without loading neighbouring cells");
        world.states.put(pos, sideways.defaultBlockState());
        check(!exposed(world, pos), "Only upright module mounts receive a top display");
        for(int height = 1; height <= 16; height++){
            double top = height / 16D;
            var occupied = new java.util.HashSet<BlockPos>();
            check(com.rieno.gadgetsandgizmos.lib.blockentity.BlockShapeClearance.clear(pos,
                    Shapes.box(0, top, 0, 1, top + .5D, 1), cell -> { occupied.add(cell); return Shapes.empty(); }),
                    "Empty slab space stays available for every mount height");
            check(occupied.contains(pos.above()) == (height > 8), "Neighbour queries follow the actual fractional display height");
        }
        System.out.println("Compute monitor space checks passed: " + checks + " assertions");
    }

    private static boolean exposed(Grid world, BlockPos pos){ return ComputeClusterMonitor.exposed(world, pos, world.getBlockState(pos), ignored -> true); }
    private static <T extends Block> T register(String id, T block){
        return Registry.register(BuiltInRegistries.BLOCK, ResourceLocation.fromNamespaceAndPath("gadgetsngizmos", id), block);
    }
    private static void check(boolean valid, String message){ if(!valid) throw new AssertionError(message); checks++; }

    private static final class Mount extends Block implements ComputerMountSurface{
        private final int height;
        private final Direction face;
        private Mount(int height, Direction face){ super(BlockBehaviour.Properties.of()); this.height = height; this.face = face; }
        @Override public int computerMountHeight(BlockState state){ return height; }
        @Override public Direction computerFace(BlockState state){ return face; }
        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context){ return Shapes.box(0, 0, 0, 1, height / 16D, 1); }
    }
    private static final class Plane extends Block implements ControllerLinkerSurface{
        private Plane(){ super(BlockBehaviour.Properties.of()); }
    }
    private static final class Grid implements BlockGetter{
        private final Map<BlockPos, BlockState> states = new HashMap<>();
        @Override public BlockState getBlockState(BlockPos pos){ return states.getOrDefault(pos, Blocks.AIR.defaultBlockState()); }
        @Override public BlockEntity getBlockEntity(BlockPos pos){ return null; }
        @Override public FluidState getFluidState(BlockPos pos){ return getBlockState(pos).getFluidState(); }
        @Override public int getHeight(){ return 384; }
        @Override public int getMinBuildHeight(){ return -64; }
    }
}
