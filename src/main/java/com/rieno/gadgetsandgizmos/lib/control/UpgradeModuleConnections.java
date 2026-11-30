package com.rieno.gadgetsandgizmos.lib.control;

import com.rieno.gadgetsandgizmos.lib.blockentity.EmbeddedBlockEntityProvider;
import com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces;
import com.rieno.gadgetsandgizmos.lib.multiblock.ConnectedBlockGroup;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// Resolve live module groups through physical mounts and caller-supplied linker positions
public final class UpgradeModuleConnections{
    private UpgradeModuleConnections(){}

    public static @Nullable UpgradeModule find(Level level, BlockPos pos){
        if(!level.isLoaded(pos)) return null;
        BlockEntity entity = level.getBlockEntity(pos);
        var module = com.rieno.gadgetsandgizmos.lib.blockentity.EmbeddedBlockEntities.find(entity, UpgradeModule.class);
        return module != null && module.enabled() ? module : null;
    }

    public static boolean interact(Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit){
        UpgradeModule module = find(level, pos);
        return module != null && module.interact(player, hand, hit);
    }

    // Scan every connected component once, even when multiple links point into it
    public static List<ConnectedBlockGroup> groups(BlockEntity controller, boolean upright, List<Link> links){
        return locatedGroups(controller, upright, links).stream().map(Cluster::group).toList();
    }

    // Count physical modules even when several inventories share one block position
    public static int moduleCount(BlockEntity controller, boolean upright, List<Link> links){
        int count = 0;
        for(var located : locatedGroups(controller, upright, links)){
            for(BlockPos pos : located.group().members()){
                UpgradeModule module = find(located.level(), pos);
                if(module != null) count += module.moduleCount();
            }
        }
        return count;
    }

    // Retain the owning level while collecting each module, including embedded previews
    public static List<UpgradeModule> modules(BlockEntity controller, boolean upright, List<Link> links){
        List<UpgradeModule> modules = new ArrayList<>();
        for(var located : locatedGroups(controller, upright, links)){
            for(BlockPos pos : located.group().members()){
                UpgradeModule module = find(located.level(), pos);
                if(module != null) modules.add(module);
            }
        }
        return List.copyOf(modules);
    }

    public static List<Cluster> clusters(BlockEntity controller, boolean upright, List<Link> links){
        return locatedGroups(controller, upright, links);
    }

    private static List<Cluster> locatedGroups(BlockEntity controller, boolean upright, List<Link> links){
        Level level = controller.getLevel();
        if(level == null) return List.of();
        List<Cluster> groups = new ArrayList<>();
        Set<Member> seen = new HashSet<>();
        for(var entity : stack(controller, upright)) add(groups, seen, level, entity.getBlockPos(), true);
        for(Direction face : Direction.values()) add(groups, seen, level, controller.getBlockPos().relative(face), true);
        for(Link link : links){
            Level target = WorldSpaces.targetLevel(level, link.body());
            if(target != null) add(groups, seen, target, link.pos(), false);
        }
        return List.copyOf(groups);
    }

    // Include the controller and loaded supporting layers up to the first disconnected surface
    public static List<BlockEntity> stack(BlockEntity controller, boolean upright){
        if(controller == null) return List.of();
        List<BlockEntity> result = new ArrayList<>();
        result.add(controller);
        Level level = controller.getLevel();
        if(upright && level != null){
            BlockPos pos = controller.getBlockPos().below();
            for(int depth = 0; depth < 32; depth++, pos = pos.below()){
                if(!level.isLoaded(pos)) break;
                var entity = level.getBlockEntity(pos);
                if(entity != null) result.add(entity);
                var state = level.getBlockState(pos);
                if(!(state.getBlock() instanceof ComputerMountSurface surface) || surface.computerFace(state) != Direction.UP
                        || surface.computerMountHeight(state) != 16 || find(level, pos) == null && !surface.connectsComputerStack(state)) break;
            }
        }
        return List.copyOf(result);
    }

    private static void add(List<Cluster> groups, Set<Member> seen, Level level, BlockPos pos, boolean attached){
        UpgradeModule module = find(level, pos);
        if(!(module instanceof BlockEntity entity)) return;
        UUID body = WorldSpaces.containingId(entity);
        if(seen.contains(new Member(level, body, pos))) return;
        ConnectedBlockGroup group = module.multiblock();
        for(BlockPos member : group.members()) seen.add(new Member(level, body, member));
        groups.add(new Cluster(level, group, attached));
    }

    public static @Nullable ControlModuleCarrier controlModuleBelow(BlockEntity controller, boolean upright){
        Level level = controller.getLevel();
        if(!upright || level == null) return null;
        UpgradeModule module = find(level, controller.getBlockPos().below());
        return module instanceof ControlModuleCarrier carrier && carrier.hasControlModule() ? carrier : null;
    }

    // Follow a packed vertical column, counting embedded modules and each layer in a shared cell
    public static @Nullable ControlModuleCarrier controlModuleBelow(BlockEntity controller, boolean upright, int maxModules){
        if(maxModules < 1) throw new IllegalArgumentException("Module limit must be positive");
        Level level = controller.getLevel();
        if(!upright || level == null) return null;
        int count = 0;
        if(controller instanceof EmbeddedBlockEntityProvider provider){
            var child = provider.getEmbeddedBlockEntityPreview();
            if(child != null){
                int height = mountHeight(child);
                var module = com.rieno.gadgetsandgizmos.lib.blockentity.EmbeddedBlockEntities.find(child, UpgradeModule.class);
                count = module == null ? 0 : module.moduleCount();
                if(height <= 0 || height >= 16 || count > maxModules) return null;
                if(module == null && (!(child.getBlockState().getBlock() instanceof ComputerMountSurface surface)
                        || !surface.connectsComputerStack(child.getBlockState()))) return null;
                var carrier = com.rieno.gadgetsandgizmos.lib.blockentity.EmbeddedBlockEntities.find(child, ControlModuleCarrier.class);
                if(carrier != null && carrier.hasControlModule()) return carrier;
            }
        }
        BlockPos pos = controller.getBlockPos().below();
        for(int depth = 0; depth < 32 && count < maxModules; depth++, pos = pos.below()){
            if(!level.isLoaded(pos)) return null;
            var entity = level.getBlockEntity(pos);
            if(entity == null || mountHeight(entity) != 16) return null;
            var module = find(level, pos);
            var state = entity.getBlockState();
            if(module == null && (!(state.getBlock() instanceof ComputerMountSurface surface)
                    || !surface.connectsComputerStack(state))) return null;
            int layers = module == null ? 0 : module.moduleCount();
            if(layers < 0 || layers > maxModules - count) return null;
            count += layers;
            var carrier = com.rieno.gadgetsandgizmos.lib.blockentity.EmbeddedBlockEntities.find(entity, ControlModuleCarrier.class);
            if(carrier != null && carrier.hasControlModule()) return carrier;
        }
        return null;
    }

    private static int mountHeight(BlockEntity entity){
        var state = entity.getBlockState();
        if(!(state.getBlock() instanceof ComputerMountSurface surface) || surface.computerFace(state) != Direction.UP) return -1;
        return surface.computerMountHeight(state);
    }

    public record Link(@Nullable UUID body, BlockPos pos){
        public Link{ pos = pos.immutable(); }
    }
    public record Cluster(Level level, ConnectedBlockGroup group, boolean attached){
        public List<UpgradeModule> modules(){
            return group.members().stream().map(pos -> find(level, pos)).filter(java.util.Objects::nonNull).toList();
        }
        public String id(){
            UUID body = WorldSpaces.containingId(level, group.origin());
            return "compute::" + level.dimension().location() + "::" + (body == null ? "world" : body) + "::" + group.origin().asLong();
        }
    }
    private record Member(Level level, @Nullable UUID body, BlockPos pos){}
}
