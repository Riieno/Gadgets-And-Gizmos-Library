package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialIsolation;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Keep every packet sent from inside a tutorial sandbox on the client
@Mixin(Connection.class)
public abstract class TutorialSandboxPacketMixin{
    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketSendListener;Z)V", at = @At("HEAD"), cancellable = true)
    private void isolateTutorialPacket(Packet<?> packet, PacketSendListener listener, boolean flush, CallbackInfo ci){
        if(TutorialIsolation.active()) ci.cancel();
    }
}
