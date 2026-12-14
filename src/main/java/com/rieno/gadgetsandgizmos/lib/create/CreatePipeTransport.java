package com.rieno.gadgetsandgizmos.lib.create;

import com.simibubi.create.content.fluids.FluidTransportBehaviour;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;

// Keep external automatic transfers out of transport controlled by a kinetic machine.
public final class CreatePipeTransport{
    private CreatePipeTransport(){}

    // Create and addon pumps own their pressure, direction, speed and filter checks.
    public static boolean allowsPassivePush(FluidTransportBehaviour pipe){
        return pipe != null && !(pipe.blockEntity instanceof KineticBlockEntity);
    }
}
