package com.rieno.gadgetsandgizmos.lib.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.rieno.gadgetsandgizmos.lib.display.DisplayLinkData;
import com.simibubi.create.api.behaviour.display.DisplaySource;
import com.simibubi.create.api.behaviour.display.DisplayTarget;
import com.simibubi.create.content.redstone.displayLink.DisplayLinkContext;
import net.minecraft.network.chat.MutableComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

// Observe transferred text without sampling a source a second time
@Mixin(DisplaySource.class)
public abstract class CreateDisplayLinkCaptureMixin{
    // Explicit output replaces automatic text through the same destination transfer API
    @Inject(method = "transferData", at = @At("HEAD"), cancellable = true, remap = false)
    private void gadgetsngizmos$output(DisplayLinkContext ctx, DisplayTarget target, int line, CallbackInfo ci){
        if(com.rieno.gadgetsandgizmos.lib.display.DisplayLinkOutput.transfer((DisplaySource)(Object)this, ctx, target, line)) ci.cancel();
    }
    @WrapOperation(method = "transferData", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/api/behaviour/display/DisplayTarget;acceptText(ILjava/util/List;Lcom/simibubi/create/content/redstone/displayLink/DisplayLinkContext;)V"), remap = false)
    private void gadgetsngizmos$capture(DisplayTarget target, int line, List<MutableComponent> text,
                                        DisplayLinkContext ctx, Operation<Void> original){
        if(!ctx.level().isClientSide) DisplayLinkData.capture(ctx, line, text);
        original.call(target, line, text, ctx);
    }
}
