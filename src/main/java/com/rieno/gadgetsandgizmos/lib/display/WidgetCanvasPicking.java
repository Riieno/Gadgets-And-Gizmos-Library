package com.rieno.gadgetsandgizmos.lib.display;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.jetbrains.annotations.Nullable;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

// Pick the topmost visible element using the same anchors, rotation and scale as canvas painting
public final class WidgetCanvasPicking{
    private WidgetCanvasPicking(){}
    public static @Nullable Hit pick(ListTag elements, int width, int height, double x, double y,
                                    boolean constrain, UnaryOperator<CompoundTag> resolve, Predicate<CompoundTag> accepts){
        for(int index = elements.size() - 1; index >= 0; index--){
            var element = resolve.apply(elements.getCompound(index).copy());
            if(element == null || element.contains("Visible") && !element.getBoolean("Visible") || !accepts.test(element)) continue;
            var layout = WidgetElementLayout.resolve(element, width, height, constrain);
            var local = layout.unproject(x, y);
            if(local.isInside(layout.bounds())) return new Hit(element, local.horizontalFraction(layout.bounds()), local.verticalFraction(layout.bounds()));
        }
        return null;
    }
    public record Hit(CompoundTag element, double x, double y){}
}
