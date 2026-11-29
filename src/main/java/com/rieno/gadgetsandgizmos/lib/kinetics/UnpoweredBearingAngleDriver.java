package com.rieno.gadgetsandgizmos.lib.kinetics;

import com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;

// Position unpowered Create bearings without changing their kinetic network's capacity
public final class UnpoweredBearingAngleDriver{
    // Prevent construction
    private UnpoweredBearingAngleDriver(){}

    // Let only a supported unpowered bearing follow a finite servo angle on the server
    public static boolean apply(KineticBlockEntity target, float angleDegrees){
        if(!(target instanceof MechanicalBearingBlockEntity bearing) || !Float.isFinite(angleDegrees)
                || bearing.getLevel() == null || bearing.getLevel().isClientSide
                || bearing.getSpeed() != 0.0F || bearing.getGeneratedSpeed() != 0.0F) return false;
        if(!bearing.isRunning()) bearing.assemble();
        bearing.setAngle(angleDegrees);
        var contraption = bearing.getMovedContraption();
        if(contraption != null) contraption.setAngle(angleDegrees);
        return true;
    }
}
