package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.config.ConfigScreenLabels;
import net.minecraft.client.resources.language.ClientLanguage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

// Supply readable names for registered mods' untranslated config entries
@Mixin(ClientLanguage.class)
public abstract class ConfigScreenLabelsLanguageMixin{
    @Shadow @Final private Map<String, String> storage;

    @Inject(method = "getOrDefault", at = @At("HEAD"), cancellable = true)
    private void gadgetsngizmos$configLabel(String key, String defaultValue, CallbackInfoReturnable<String> cir){
        if(key == null || storage.containsKey(key)) return;
        String label = ConfigScreenLabels.label(key);
        if(label != null) cir.setReturnValue(label);
    }

    @Inject(method = "has", at = @At("RETURN"), cancellable = true)
    private void gadgetsngizmos$hasConfigLabel(String key, CallbackInfoReturnable<Boolean> cir){
        if(!cir.getReturnValueZ() && ConfigScreenLabels.label(key) != null) cir.setReturnValue(true);
    }
}
