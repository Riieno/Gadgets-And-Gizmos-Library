package com.rieno.gadgetsandgizmos.lib.mixin;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.lowdragmc.lowdraglib2.nodegraphtookit.model.graph.CustomGraphModelImpl;
import com.lowdragmc.lowdraglib2.nodegraphtookit.model.node.NodeModel;
import com.verr1.synaxis.content.blocks.circuit.ldgraph.CircuitLdGraphBlueprintAdapter;
import com.verr1.synaxis.foundation.cimulink.core.circuit.NodeDef;
import com.verr1.synaxis.foundation.cimulink.core.circuit.NodeId;
import com.verr1.synaxis.foundation.cimulink.game.circuit.GraphLayout;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.joml.Vector2f;

// Reuse Synaxis's stock node factory and saved-layout placement
@Pseudo
@Mixin(targets = "com.verr1.synaxis.content.blocks.circuit.ldgraph.CircuitLdGraphBlueprintAdapter", remap = false)
public interface SynaxisCircuitLdGraphBlueprintAdapterAccessor {
    @Invoker("createComponentNode")
    static NodeModel createthrusters$createComponentNode(CustomGraphModelImpl graph,
                                                          GraphLayout layout, NodeDef node, int[] grid) {
        throw new AssertionError();
    }

    @Invoker("graphPosition")
    static Vector2f gadgetsngizmos$graphPosition(GraphLayout layout, NodeId id, int[] grid){
        throw new AssertionError();
    }
}
