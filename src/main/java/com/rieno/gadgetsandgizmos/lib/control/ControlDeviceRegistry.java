package com.rieno.gadgetsandgizmos.lib.control;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.rieno.gadgetsandgizmos.lib.discovery.ControllerDiscoveryKind;
import com.rieno.gadgetsandgizmos.lib.discovery.ControllerDiscoveryNode;
import com.rieno.gadgetsandgizmos.lib.display.AccDisplaySourceRegistry;
import com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

// Share device identity and loaded adjacency without depending on a consumer's namespace
public final class ControlDeviceRegistry{
    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        CONSTANTS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    public enum Kind{ COMPUTER, DISPLAY, CAMERA, SHIP_MODULE }
    private static final Map<Block, Kind> TYPES = new LinkedHashMap<>();
    private ControlDeviceRegistry(){}

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        FUNCTIONS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Register each consumer's own block after its deferred registry has completed
    public static synchronized void register(Block block, Kind kind){
        Objects.requireNonNull(block); Objects.requireNonNull(kind);
        if(TYPES.putIfAbsent(block, kind) != null) throw new IllegalStateException("Control device already registered: " + BuiltInRegistries.BLOCK.getKey(block));
    }

    public static synchronized @Nullable Kind kind(String blockId){
        ResourceLocation id = ResourceLocation.tryParse(blockId == null ? "" : blockId);
        return id == null ? null : TYPES.get(BuiltInRegistries.BLOCK.get(id));
    }
    public static boolean isDisplay(String blockId){ return kind(blockId) == Kind.DISPLAY; }
    public static boolean isCamera(String blockId){ return kind(blockId) == Kind.CAMERA; }

    // Preserve existing display identifiers while normalizing connected panels to their root
    public static @Nullable ControllerDiscoveryNode describe(@Nullable BlockEntity candidate){
        if(candidate == null || candidate.isRemoved()) return null;
        BlockEntity be = candidate;
        Kind kind;
        synchronized(ControlDeviceRegistry.class){ kind = TYPES.get(be.getBlockState().getBlock()); }
        if(be instanceof ControlDisplay display){
            var root = display.networkRoot();
            if(root != null) be = root.displayBlockEntity();
            kind = Kind.DISPLAY;
        }else if(be instanceof ControlComputer) kind = Kind.COMPUTER;
        boolean source = AccDisplaySourceRegistry.isSource(be);
        if(kind == null && !source) return null;
        var scope = WorldSpaces.containingId(be);
        var pos = be.getBlockPos();
        String group = scope == null ? "world" : "sublevel:" + scope;
        String blockId = BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()).toString();
        ControllerDiscoveryKind discovery = kind == Kind.DISPLAY ? ControllerDiscoveryKind.DISPLAY
                : kind == Kind.CAMERA || source ? ControllerDiscoveryKind.DISPLAY_ADAPTER : ControllerDiscoveryKind.MACHINE;
        String id = discovery == ControllerDiscoveryKind.DISPLAY ? "acc_display::" + group + "::" + pos.asLong()
                : discovery == ControllerDiscoveryKind.DISPLAY_ADAPTER ? "display_source::" + group + "::" + pos.asLong()
                : blockId + "@" + pos.asLong() + "#" + (scope == null ? "world" : scope);
        return new ControllerDiscoveryNode(id, discovery, group, blockId,
                be.getBlockState().getBlock().getName().getString() + " [" + pos.toShortString() + "]", scope, pos);
    }

    // Query all six loaded neighbors in the origin's own world space
    public static List<ControllerDiscoveryNode> adjacent(BlockEntity origin){
        if(origin == null || origin.getLevel() == null) return List.of();
        Map<String, ControllerDiscoveryNode> nodes = new LinkedHashMap<>();
        var scope = WorldSpaces.containingId(origin);
        for(Direction face : Direction.values()){
            var be = WorldSpaces.loadedBlockEntity(origin.getLevel(), scope, origin.getBlockPos().relative(face));
            var node = describe(be);
            if(node != null) nodes.putIfAbsent(node.nodeId(), node);
        }
        return List.copyOf(nodes.values());
    }
}
