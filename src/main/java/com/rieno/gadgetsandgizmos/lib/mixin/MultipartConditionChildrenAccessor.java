package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.client.render.MultipartConditionTree;
import net.minecraft.client.renderer.block.model.multipart.AndCondition;
import net.minecraft.client.renderer.block.model.multipart.Condition;
import net.minecraft.client.renderer.block.model.multipart.OrCondition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin({AndCondition.class, OrCondition.class})
public interface MultipartConditionChildrenAccessor extends MultipartConditionTree{
    @Override
    @Accessor("conditions")
    Iterable<? extends Condition> gadgetsngizmos$conditionChildren();
}
