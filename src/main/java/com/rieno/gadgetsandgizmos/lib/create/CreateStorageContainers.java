package com.rieno.gadgetsandgizmos.lib.create;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.simibubi.create.foundation.blockEntity.IMultiBlockEntityContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.Capabilities;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// Classify Create and Create addon storage blocks and describe their multiblock extent
public final class CreateStorageContainers{
    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        CONSTANTS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    public static final String CREATE = "create";
    private static final List<String> ITEM_WORDS = List.of("vault", "chest");
    private static final List<String> FLUID_WORDS = List.of("tank", "vessel");
    private static final List<String> ENERGY_WORDS = List.of("battery", "accumulator", "capacitor");
    private static final Map<String, Boolean> FAMILY = new ConcurrentHashMap<>();
    private CreateStorageContainers(){}

    public enum Kind{
        ITEMS("items"), FLUIDS("fluids"), ENERGY("energy");
        private final String id;
        Kind(String id){ this.id = id; }
        public String id(){ return id; }

        public static Kind fromId(String id){
            for(var val : values()) if(val.id.equals(id)) return val;
            return null;
        }
    }

    // Describe the loaded block volume owned by a storage controller
    public record Extent(BlockPos origin, int sizeX, int sizeY, int sizeZ, Direction.Axis axis){
        public boolean vertical(){ return axis == Direction.Axis.Y; }
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        FUNCTIONS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Check whether a namespace belongs to Create or a loaded mod which depends on it
    public static boolean createFamily(String namespace){
        if(namespace == null || namespace.isBlank()) return false;
        if(CREATE.equals(namespace)) return true;
        return FAMILY.computeIfAbsent(namespace, key -> ModList.get().getModContainerById(key)
                .map(container -> container.getModInfo().getDependencies().stream()
                        .anyMatch(dependency -> CREATE.equals(dependency.getModId())))
                .orElse(false));
    }

    // Accept vaults, chests, tanks, vessels and FE storage; the include tag admits any other storage block
    public static Kind kind(BlockEntity target, TagKey<Block> include, TagKey<Block> exclude){
        if(target == null || target.isRemoved() || target.getLevel() == null) return null;
        var state = target.getBlockState();
        if(exclude != null && state.is(exclude)) return null;
        boolean tagged = include != null && state.is(include);
        var id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if(!tagged && !createFamily(id.getNamespace())) return null;
        String name = (id.getPath() + " " + target.getClass().getSimpleName()).toLowerCase(Locale.ROOT);
        boolean items = has(target, Capabilities.ItemHandler.BLOCK);
        boolean fluids = has(target, Capabilities.FluidHandler.BLOCK);
        boolean energy = has(target, Capabilities.EnergyStorage.BLOCK);
        if(matches(name, ITEM_WORDS) && items) return Kind.ITEMS;
        if(matches(name, FLUID_WORDS) && (fluids || items)) return fluids ? Kind.FLUIDS : Kind.ITEMS;
        if(matches(name, ENERGY_WORDS) && energy) return Kind.ENERGY;
        if(!tagged) return null;
        return items ? Kind.ITEMS : fluids ? Kind.FLUIDS : energy ? Kind.ENERGY : null;
    }

    // Get the controller of a Create multiblock, or the block itself
    public static BlockEntity controller(BlockEntity target){
        if(target instanceof IMultiBlockEntityContainer multi){
            BlockEntity root = multi.getControllerBE();
            return root == null ? target : root;
        }
        return target;
    }

    public static Extent extent(BlockEntity root){
        BlockPos pos = root.getBlockPos();
        if(root instanceof IMultiBlockEntityContainer multi){
            int width = Math.max(1, multi.getWidth()), height = Math.max(1, multi.getHeight());
            return switch(multi.getMainConnectionAxis()){
                case X -> new Extent(pos, height, width, width, Direction.Axis.X);
                case Z -> new Extent(pos, width, width, height, Direction.Axis.Z);
                default -> new Extent(pos, width, height, width, Direction.Axis.Y);
            };
        }
        var state = root.getBlockState();
        Direction.Axis axis = state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                ? state.getValue(BlockStateProperties.HORIZONTAL_FACING).getAxis()
                : state.hasProperty(BlockStateProperties.HORIZONTAL_AXIS)
                ? state.getValue(BlockStateProperties.HORIZONTAL_AXIS) : Direction.Axis.X;
        return new Extent(pos, 1, 1, 1, axis);
    }

    // Get loaded members sharing the controller's type, without loading chunks
    public static List<BlockEntity> members(BlockEntity root){
        if(root == null || root.getLevel() == null) return List.of();
        var extent = extent(root);
        List<BlockEntity> res = new ArrayList<>();
        for(BlockPos pos : BlockPos.betweenClosed(extent.origin(), extent.origin().offset(extent.sizeX() - 1, extent.sizeY() - 1, extent.sizeZ() - 1))){
            if(!root.getLevel().isLoaded(pos)) continue;
            var member = root.getLevel().getBlockEntity(pos);
            if(member == null || member.getType() != root.getType() || controller(member) != root) continue;
            res.add(member);
        }
        if(!res.contains(root)) res.addFirst(root);
        return List.copyOf(res);
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        HELPERS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    private static boolean matches(String name, List<String> words){
        for(String word : words) if(name.contains(word)) return true;
        return false;
    }

    private static <T> boolean has(BlockEntity target, BlockCapability<T, Direction> capability){
        var level = target.getLevel();
        if(level.getCapability(capability, target.getBlockPos(), target.getBlockState(), target, null) != null) return true;
        for(Direction side : Direction.values()){
            if(level.getCapability(capability, target.getBlockPos(), target.getBlockState(), target, side) != null) return true;
        }
        return false;
    }
}
