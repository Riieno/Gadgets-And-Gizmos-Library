package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.physics.SubLevelGravityApi;
import dev.ryanhcode.sable.ActiveSableCompanion;
import dev.ryanhcode.sable.companion.SableCompanion;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;

// Gravity changes the direction below the feet, not the player's existing position
@Mixin(value = ActiveSableCompanion.class, remap = false)
public abstract class SubLevelGravityFeetMixin implements SableCompanion{
    @Override
    public Vector3d getFeetPos(Entity entity, float distanceDown, @Nullable Quaterniondc orientation){
        if(orientation == null || !SubLevelGravityApi.isActive(entity)){
            return SableCompanion.super.getFeetPos(entity, distanceDown, orientation);
        }
        Vector3d axis = orientation.transform(new Vector3d(0, 1, 0));
        Vec3 up = new Vec3(axis.x, axis.y, axis.z);
        Vec3 feet = entity.position().subtract(up.scale(distanceDown));
        return new Vector3d(feet.x, feet.y, feet.z);
    }
}
