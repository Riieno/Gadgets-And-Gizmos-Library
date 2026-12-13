package com.rieno.gadgetsandgizmos.lib.client.render;

import net.minecraft.client.renderer.block.model.multipart.Condition;

// Inspect vanilla condition children before deciding whether compilation can be shared
public interface MultipartConditionTree{
    Iterable<? extends Condition> gadgetsngizmos$conditionChildren();
}
