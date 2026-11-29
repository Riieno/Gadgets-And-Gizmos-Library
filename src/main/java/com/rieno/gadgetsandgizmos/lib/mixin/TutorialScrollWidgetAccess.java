package com.rieno.gadgetsandgizmos.lib.mixin;

import net.minecraft.client.gui.components.AbstractScrollWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

// Read and set the scroll position of scrolling widgets such as multi-line text boxes
@Mixin(AbstractScrollWidget.class)
public interface TutorialScrollWidgetAccess{
    @Invoker("scrollAmount")
    double gadgetsngizmos$scrollAmount();
    @Invoker("setScrollAmount")
    void gadgetsngizmos$setScrollAmount(double amount);
}
