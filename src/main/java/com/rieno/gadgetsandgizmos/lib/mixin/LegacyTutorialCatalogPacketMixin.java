package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialRuntime;
import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialRuntimeWire;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.lang.invoke.MethodHandles;

@Pseudo
@Mixin(targets = "com.rieno.guidedtutorials.tutorial.TutorialData$Sync", remap = false)
public abstract class LegacyTutorialCatalogPacketMixin{
    @Shadow @Final @Mutable private static StreamCodec<RegistryFriendlyByteBuf, Object> CODEC;
    @Inject(method = "<clinit>", at = @At("TAIL"))
    private static void rawCatalog(CallbackInfo ci){
        if(!TutorialRuntime.active(TutorialRuntime.STANDALONE)) CODEC = TutorialRuntimeWire.catalog(MethodHandles.lookup());
    }
}
