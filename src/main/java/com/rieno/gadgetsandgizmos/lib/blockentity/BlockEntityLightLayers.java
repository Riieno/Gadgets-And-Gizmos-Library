package com.rieno.gadgetsandgizmos.lib.blockentity;

import net.minecraft.core.Direction;
import java.util.List;

// Supply small emissive indicator faces without multiplying block-state variants
public interface BlockEntityLightLayers{
    record Light(double x, double y, double width, double height, double offsetY, Direction facing, int color){}
    List<Light> lightLayers();
}
