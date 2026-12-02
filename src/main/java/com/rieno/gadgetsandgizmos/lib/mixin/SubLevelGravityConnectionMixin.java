package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.physics.SubLevelGravityApi;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// World-up motion is ordinary falling when the authoritative gravity frame is inverted
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class SubLevelGravityConnectionMixin{
    @Shadow public ServerPlayer player;
    @Shadow private boolean clientIsFloating;

    @Inject(method = "handleMovePlayer", at = @At("RETURN"))
    private void gadgetsngizmos$orientedFalling(ServerboundMovePlayerPacket packet, CallbackInfo ci){
        if(SubLevelGravityApi.isActive(player)) clientIsFloating = false;
    }
}
