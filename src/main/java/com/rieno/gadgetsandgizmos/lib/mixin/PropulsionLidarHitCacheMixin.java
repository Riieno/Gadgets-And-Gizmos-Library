package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.compat.propulsion.LidarHitCache;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Keep the hit from each lidar's own redstone sweep, which already uses its detection settings and filter
@Pseudo
@Mixin(targets = "dev.propulsionteam.propulsionsimulated.content.lidar.LidarBlockEntity", remap = false)
public abstract class PropulsionLidarHitCacheMixin implements LidarHitCache{
    @Unique private Object gadgetsngizmos$hit;
    @Unique private long gadgetsngizmos$hitTick = Long.MIN_VALUE;
    @Unique private boolean gadgetsngizmos$sweeping;

    @Inject(method = "computeSignal", at = @At("HEAD"), require = 0)
    private void gadgetsngizmos$beginSweep(CallbackInfoReturnable<Integer> cir){
        gadgetsngizmos$sweeping = true;
        gadgetsngizmos$hit = null;
        var level = ((BlockEntity)(Object)this).getLevel();
        gadgetsngizmos$hitTick = level == null ? Long.MIN_VALUE : level.getGameTime();
    }

    @Inject(method = "computeSignal", at = @At("RETURN"), require = 0)
    private void gadgetsngizmos$endSweep(CallbackInfoReturnable<Integer> cir){
        gadgetsngizmos$sweeping = false;
    }

    // Scans and raycasts started by computers use their own options, so only the sweep's ray is kept
    @Inject(method = "raycast", at = @At("RETURN"), require = 0)
    private void gadgetsngizmos$keepHit(CallbackInfoReturnable<Object> cir){
        if(gadgetsngizmos$sweeping) gadgetsngizmos$hit = cir.getReturnValue();
    }

    @Override public Object gadgetsngizmos$lidarHit(){ return gadgetsngizmos$hit; }
    @Override public long gadgetsngizmos$lidarHitTick(){ return gadgetsngizmos$hitTick; }
}
