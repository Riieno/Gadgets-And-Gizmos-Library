package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.physics.SableLevelApi;
import com.rieno.gadgetsandgizmos.lib.physics.SubLevelGravityApi;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Quaterniond;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Sable skips its ordinary heading carry for entities with custom gravity
@Mixin(GameRenderer.class)
public abstract class SubLevelGravityYawMixin{
    @Shadow @Final private Minecraft minecraft;
    @Unique private final Quaterniond gadgetsngizmos$lastDeckOrientation = new Quaterniond();
    @Unique private SubLevelGravityApi.Frame gadgetsngizmos$headingFrame;
    @Unique private LocalPlayer gadgetsngizmos$headingPlayer;

    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void gadgetsngizmos$carryHeading(DeltaTracker tracker, CallbackInfo ci){
        LocalPlayer player = minecraft.player;
        var body = player == null ? null : SableLevelApi.tracking(player);
        var frame = player instanceof SubLevelGravityApi.Access access ? access.gravityFrame() : null;
        if(!(body instanceof ClientSubLevel client) || body.isRemoved() || frame == null
                || !body.getUniqueId().equals(frame.subLevelId()) || !SubLevelGravityApi.isActive(player)){
            gadgetsngizmos$headingFrame = null;
            gadgetsngizmos$headingPlayer = null;
            return;
        }
        var current = client.renderPose(tracker.getGameTimeDeltaPartialTick(true)).orientation();
        if(player == gadgetsngizmos$headingPlayer && frame.equals(gadgetsngizmos$headingFrame)){
            float delta = (float) SubLevelGravityApi.headingChange(gadgetsngizmos$lastDeckOrientation, current, frame.localUp());
            player.setYRot(player.getYRot() + delta);
            player.yRotO += delta;
            player.yBodyRot += delta;
            player.yBodyRotO += delta;
            player.yHeadRot += delta;
            player.yHeadRotO += delta;
        }
        gadgetsngizmos$lastDeckOrientation.set(current);
        gadgetsngizmos$headingFrame = frame;
        gadgetsngizmos$headingPlayer = player;
    }

    @Inject(method = "resetData", at = @At("HEAD"))
    private void gadgetsngizmos$resetHeading(CallbackInfo ci){
        gadgetsngizmos$headingFrame = null;
        gadgetsngizmos$headingPlayer = null;
    }
}
