package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.compat.computercraft.ComputerCraftTerminalState;
import com.rieno.gadgetsandgizmos.lib.script.TerminalColors;
import dan200.computercraft.shared.computer.terminal.TerminalState;
import net.minecraft.network.FriendlyByteBuf;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Transfer direct colors independently of native or UTF-8 terminal text encoding
@Mixin(value = TerminalState.class, remap = false)
public abstract class ComputerCraftTerminalStateMixin implements ComputerCraftTerminalState{
    @Shadow @Final private byte[] contents;
    @Unique private byte[] gadgetsngizmos$colors = new byte[0];

    @Override public byte[] terminalColors(){ return gadgetsngizmos$colors.clone(); }
    @Override public void terminalColors(byte[] data){
        if(data.length > TerminalColors.MAX_BYTES) throw new IllegalArgumentException("Invalid terminal color data");
        gadgetsngizmos$colors = data.clone();
    }
    @Override public byte[] nativeContents(){ return contents.clone(); }

    @Inject(method = "write(Lnet/minecraft/network/FriendlyByteBuf;)V", at = @At("RETURN"), require = 0)
    private void gadgetsngizmos$write(FriendlyByteBuf buf, CallbackInfo ci){ buf.writeByteArray(gadgetsngizmos$colors); }
    @Inject(method = "<init>(Lnet/minecraft/network/FriendlyByteBuf;)V", at = @At("RETURN"), require = 0)
    private void gadgetsngizmos$read(FriendlyByteBuf buf, CallbackInfo ci){
        gadgetsngizmos$colors = buf.readByteArray(TerminalColors.MAX_BYTES);
    }
    @Inject(method = "size", at = @At("RETURN"), cancellable = true, require = 0)
    private void gadgetsngizmos$size(CallbackInfoReturnable<Integer> cir){
        cir.setReturnValue(cir.getReturnValue() + net.minecraft.network.VarInt.getByteSize(gadgetsngizmos$colors.length) + gadgetsngizmos$colors.length);
    }
}
