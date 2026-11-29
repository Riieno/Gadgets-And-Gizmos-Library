package com.rieno.gadgetsandgizmos.lib.kinetics;

import com.rieno.gadgetsandgizmos.lib.virtualkinetics.VirtualKineticPos;
import com.rieno.gadgetsandgizmos.lib.virtualkinetics.VirtualKineticSourceLink;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

// Compare rotation state without merging different source slots at the same position
public record KineticPropagationState(int speed, @Nullable Long network, @Nullable BlockPos source, int slot){
    // Freeze caller-owned positions before using this snapshot as a traversal key
    public KineticPropagationState{
        source = source == null ? null : source.immutable();
    }

    // Capture the state which determines the next source propagation step
    public static KineticPropagationState capture(KineticBlockEntity node){
        int slot = node instanceof VirtualKineticSourceLink link ? link.ct$getConnectedVirtualKineticSlot() : -1;
        if(node.source instanceof VirtualKineticPos pos) slot = pos.ct$getVirtualSlot();
        return new KineticPropagationState(Float.floatToIntBits(node.getTheoreticalSpeed()), node.network,
                node.source == null ? null : node.source.immutable(), slot);
    }
}
