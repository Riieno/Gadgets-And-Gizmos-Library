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
        if(entity instanceof UpgradeModule module) return module.enabled() ? module : null;
        if(entity instanceof EmbeddedBlockEntityProvider provider
                && provider.getEmbeddedBlockEntityPreview() instanceof UpgradeModule module) return module.enabled() ? module : null;
        return null;
    }

    public static boolean interact(Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit){
        UpgradeModule module = find(level, pos);
        return module != null && module.interact(player, hand, hit);
    }

    // Scan every connected component once, even when multiple links point into it
    public static List<ConnectedBlockGroup> groups(BlockEntity controller, boolean upright, List<Link> links){
        return locatedGroups(controller, upright, links).stream().map(LocatedGroup::group).toList();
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

    private static List<LocatedGroup> locatedGroups(BlockEntity controller, boolean upright, List<Link> links){
        Level level = controller.getLevel();
        if(level == null) return List.of();
        List<LocatedGroup> groups = new ArrayList<>();
        Set<Member> seen = new HashSet<>();
        add(groups, seen, level, controller.getBlockPos());
        if(upright) add(groups, seen, level, controller.getBlockPos().below());
        for(Link link : links){
            Level target = WorldSpaces.targetLevel(level, link.body());
            if(target != null) add(groups, seen, target, link.pos());
        }
        return List.copyOf(groups);
    }

    private static void add(List<LocatedGroup> groups, Set<Member> seen, Level level, BlockPos pos){
        UpgradeModule module = find(level, pos);
        if(!(module instanceof BlockEntity entity)) return;
        UUID body = WorldSpaces.containingId(entity);
        if(seen.contains(new Member(body, pos))) return;
        ConnectedBlockGroup group = module.multiblock();
        for(BlockPos member : group.members()) seen.add(new Member(body, member));
        groups.add(new LocatedGroup(level, group));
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
        if(controller instanceof EmbeddedBlockEntityProvider provider
                && provider.getEmbeddedBlockEntityPreview() instanceof UpgradeModule module){
            int height = mountHeight(module);
            count = module.moduleCount();
            if(height <= 0 || height >= 16 || count < 1 || count > maxModules) return null;
            if(module instanceof ControlModuleCarrier carrier && carrier.hasControlModule()) return carrier;
        }
        for(BlockPos pos = controller.getBlockPos().below(); count < maxModules; pos = pos.below()){
            UpgradeModule module = find(level, pos);
            if(module == null || mountHeight(module) != 16) return null;
            int layers = module.moduleCount();
            if(layers < 1 || layers > maxModules - count) return null;
            count += layers;
            if(module instanceof ControlModuleCarrier carrier && carrier.hasControlModule()) return carrier;
        }
        return null;
    }

    private static int mountHeight(UpgradeModule module){
        if(!(module instanceof BlockEntity entity)) return -1;
        var state = entity.getBlockState();
        if(!(state.getBlock() instanceof ComputerMountSurface surface) || surface.computerFace(state) != Direction.UP) return -1;
        return surface.computerMountHeight(state);
    }

    public record Link(@Nullable UUID body, BlockPos pos){
        public Link{ pos = pos.immutable(); }
    }
    private record LocatedGroup(Level level, ConnectedBlockGroup group){}
    private record Member(@Nullable UUID body, BlockPos pos){}
}
