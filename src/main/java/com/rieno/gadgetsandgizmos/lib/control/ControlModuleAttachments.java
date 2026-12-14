package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

// Resolve presence and physical support without exposing consumer block types
public final class ControlModuleAttachments{
    public enum State{ ABSENT, SUPPORTED, UNSUPPORTED }

    private ControlModuleAttachments(){}

    public static State resolve(ControlComputer computer, boolean upright,
            Direction normal, int maxModules){
        var host = computer.controlBlockEntity();
        var level = host.getLevel();
        if(level == null) return State.ABSENT;
        boolean unsupported = false;

        var carrier = UpgradeModuleConnections.controlModuleBelow(host, upright, maxModules);
        if(carrier != null){
            if(carrier.isControlModuleSupported()) return State.SUPPORTED;
            unsupported = true;
        }

        BlockState embedded = computer.getEmbeddedBlockState();
        if(embedded != null && embedded.getBlock() instanceof ControlModuleMount mount){
            if(mount.controlFace(embedded) == normal
                    && mount.isSupported(embedded, level, host.getBlockPos())) return State.SUPPORTED;
            unsupported = true;
        }

        for(Direction dir : Direction.values()){
            var pos = host.getBlockPos().relative(dir);
            if(!level.hasChunkAt(pos)) continue;
            BlockState state = level.getBlockState(pos);
            if(!(state.getBlock() instanceof ControlModuleMount mount)) continue;
            boolean connected = mount.supportsComputer(state, normal, dir);
            if(!connected && dir != normal.getOpposite()) continue;
            if(connected && mount.isSupported(state, level, pos)) return State.SUPPORTED;
            unsupported = true;
        }
        return unsupported ? State.UNSUPPORTED : State.ABSENT;
    }
}
