package com.rieno.gadgetsandgizmos.lib.mixin;

import net.minecraft.client.gui.components.AbstractSliderButton;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

// Read and set any slider's value so tutorial steps can start with sliders in place
@Mixin(AbstractSliderButton.class)
public interface TutorialSliderAccess{
    @Accessor("value")
    double gadgetsngizmos$value();
    @Invoker("setValue")
    void gadgetsngizmos$setValue(double value);
}
