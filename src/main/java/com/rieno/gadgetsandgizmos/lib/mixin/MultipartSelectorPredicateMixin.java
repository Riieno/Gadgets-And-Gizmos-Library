package com.rieno.gadgetsandgizmos.lib.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.rieno.gadgetsandgizmos.lib.client.render.ModelConditionCache;
import net.minecraft.client.renderer.block.model.multipart.Condition;
import net.minecraft.client.renderer.block.model.multipart.Selector;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.function.Predicate;

// A resource reload supplies new selectors, so no process-wide model cache retains old resources.
@Mixin(Selector.class)
public abstract class MultipartSelectorPredicateMixin{
    @Unique private final ModelConditionCache gadgetsngizmos$predicates = new ModelConditionCache();

    @WrapOperation(method = "getPredicate", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/block/model/multipart/Condition;getPredicate(Lnet/minecraft/world/level/block/state/StateDefinition;)Ljava/util/function/Predicate;"), require = 0)
    private Predicate<BlockState> gadgetsngizmos$compiledPredicate(Condition condition,
            StateDefinition<Block, BlockState> definition, Operation<Predicate<BlockState>> original){
        return gadgetsngizmos$predicates.getIfReusable(condition, definition, (source, schema) -> original.call(source, schema));
    }
}
