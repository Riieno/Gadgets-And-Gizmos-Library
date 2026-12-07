package com.rieno.gadgetsandgizmos.lib.mixin;

import net.createmod.catnip.lang.LangBuilder;
import net.minecraft.network.chat.MutableComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.List;

// Build synchronized shop tooltips without reading a dedicated server's absent client
@Pseudo
@Mixin(targets = {
        "dev.ithundxr.createnumismatics.content.salepoint.SalepointBlockEntity",
        "dev.ithundxr.createnumismatics.content.salepoint.states.ItemSalepointState",
        "dev.ithundxr.createnumismatics.content.salepoint.states.FluidSalepointState",
        "dev.ithundxr.createnumismatics.content.salepoint.states.EnergySalepointState"
}, remap = false)
public abstract class NumismaticsServerTooltipMixin{
    @Redirect(method = "createTooltip", at = @At(value = "INVOKE",
            target = "Lnet/createmod/catnip/lang/LangBuilder;forGoggles(Ljava/util/List;)V"), require = 0)
    private void serverTooltip(LangBuilder line, List<? super MutableComponent> tooltip){
        line.addTo(tooltip);
    }
}
