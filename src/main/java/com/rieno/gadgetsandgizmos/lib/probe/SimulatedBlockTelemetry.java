package com.rieno.gadgetsandgizmos.lib.probe;

import com.rieno.gadgetsandgizmos.lib.physics.SableTransformApi;
import com.rieno.gadgetsandgizmos.lib.physics.WorldSpaces;
import dev.simulated_team.simulated.content.blocks.altitude_sensor.AltitudeSensorBlockEntity;
import dev.simulated_team.simulated.content.blocks.nav_table.NavTableBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// Read optional sensor values through Minecraft types so consumers retain neutral signatures
public final class SimulatedBlockTelemetry{
    private SimulatedBlockTelemetry(){}

    public static boolean isNavigationTable(@Nullable BlockEntity target){ return target instanceof NavTableBlockEntity; }

    public static @Nullable Vec3 targetCoordinates(@Nullable BlockEntity target){
        return target instanceof NavTableBlockEntity table ? table.getTargetPosition(true) : null;
    }

    public static @Nullable Double readNumber(@Nullable BlockEntity target, String port){
        if("altitude".equals(port) && target instanceof AltitudeSensorBlockEntity sensor) return (double) sensor.getWorldHeight();
        if(!(target instanceof NavTableBlockEntity table)) return null;
        if("angle_to_target".equals(port)) return (double) table.getRelativeAngle();
        if(!"distance_to_target".equals(port)) return null;
        Vec3 localTarget = table.getTargetPosition(false);
        if(localTarget == null) return -1.0D;
        Vec3 from = WorldSpaces.toWorldPosition(table, table.getBlockPos().getCenter());
        Vec3 to = SableTransformApi.projectOut(table.getLevel(), localTarget);
        return Math.hypot(from.x - to.x, from.z - to.z);
    }
}
