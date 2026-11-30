package com.rieno.gadgetsandgizmos.lib.control;

import com.rieno.gadgetsandgizmos.lib.blockentity.BlockShapeClearance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

// Publish one sample per exposed cluster without loading chunks or allocating display block entities
public final class ComputeClusterMonitor{
    private static final Set<Source> TRACKED = Collections.newSetFromMap(new WeakHashMap<>());
    private static boolean installed;
    private ComputeClusterMonitor(){}

    public interface Source extends UpgradeModule{
        boolean computeMonitorEnabled();
        ComputeMonitorSnapshot computeMonitorSnapshot();
        void updateComputeMonitor(ComputeMonitorSnapshot snapshot);
    }

    public static synchronized void track(Source source){
        if(!installed){ installed = true; NeoForge.EVENT_BUS.addListener(ComputeClusterMonitor::tick); }
        TRACKED.add(source);
    }

    // Check the real owner and the space above it on both sides, including between server samples
    public static boolean exposed(BlockEntity entity){
        var level = entity.getLevel();
        if(level == null || entity.isRemoved() || level.getBlockEntity(entity.getBlockPos()) != entity) return false;
        return exposed(level, entity.getBlockPos(), entity.getBlockState(), level::isLoaded);
    }

    // Test the actual half-block display volume, including free space within the module's own cell
    public static boolean exposed(BlockGetter level, BlockPos pos, BlockState state, java.util.function.Predicate<BlockPos> loaded){
        if(!(state.getBlock() instanceof ComputerMountSurface surface) || surface.computerFace(state) != Direction.UP
                || surface.computerMountHeight(state) <= 0 || surface.computerMountHeight(state) > 16) return false;
        double top = surface.computerMountHeight(state) / 16D;
        return BlockShapeClearance.clear(pos, Shapes.box(0, top, 0, 1, top + .5D, 1), cell -> {
            if(!loaded.test(cell)) return null;
            var obstacle = level.getBlockState(cell);
            return obstacle.getBlock() instanceof ControllerLinkerSurface ? Shapes.empty() : obstacle.getShape(level, cell);
        });
    }

    private static synchronized void tick(ServerTickEvent.Post event){
        var server = event.getServer();
        int tick = server.getTickCount();
        if(tick % 5 != 0) return;
        Map<Level, Map<BlockPos, ComputeMonitorSnapshot>> sampled = new IdentityHashMap<>();
        for(var source : List.copyOf(TRACKED)){
            if(!(source instanceof BlockEntity entity) || entity.getLevel() == null || entity.getLevel().getServer() != server) continue;
            var level = entity.getLevel();
            if(entity.isRemoved() || level.getBlockEntity(entity.getBlockPos()) != entity){ TRACKED.remove(source); continue; }
            if(!source.enabled() || !source.computeMonitorEnabled() || !exposed(entity)){
                source.updateComputeMonitor(ComputeMonitorSnapshot.NONE);
                continue;
            }
            var samples = sampled.computeIfAbsent(level, ignored -> new HashMap<>());
            var snapshot = samples.get(entity.getBlockPos());
            if(snapshot == null){
                var group = source.multiblock();
                List<UpgradeModule> modules = new ArrayList<>();
                Set<UpgradeModule> seen = Collections.newSetFromMap(new IdentityHashMap<>());
                for(var pos : group.members()){
                    var module = UpgradeModuleConnections.find(level, pos);
                    if(module != null && seen.add(module)) modules.add(module);
                }
                snapshot = ComputeClusterStats.monitor(ComputeClusterStats.describe(server, modules));
                for(var pos : group.members()) samples.put(pos, snapshot);
            }
            source.updateComputeMonitor(snapshot);
        }
    }

}
