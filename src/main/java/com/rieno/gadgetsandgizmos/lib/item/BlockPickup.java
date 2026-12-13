package com.rieno.gadgetsandgizmos.lib.item;

import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

// Issue pickup loot only after the original block has actually left its world position
public final class BlockPickup{
    private BlockPickup(){}

    public static InteractionResult pickup(UseOnContext ctx, Supplier<List<ItemStack>> drops,
            BooleanSupplier remove, Runnable feedback){
        var level = ctx.getLevel();
        var pos = ctx.getClickedPos();
        var player = ctx.getPlayer();
        if(player == null || !player.mayBuild()) return InteractionResult.FAIL;
        if(level.isClientSide) return InteractionResult.SUCCESS;
        var state = level.getBlockState(pos);
        if(state.isAir()) return InteractionResult.PASS;
        var entity = level.getBlockEntity(pos);
        var event = new BlockEvent.BreakEvent(level, pos, state, player);
        NeoForge.EVENT_BUS.post(event);
        if(event.isCanceled()) return InteractionResult.SUCCESS;
        if(level.getBlockState(pos) != state || level.getBlockEntity(pos) != entity) return InteractionResult.FAIL;
        List<ItemStack> captured = drops.get().stream().map(ItemStack::copy).toList();
        if(level.getBlockState(pos) != state || level.getBlockEntity(pos) != entity) return InteractionResult.FAIL;
        if(!remove.getAsBoolean() || level.getBlockState(pos).is(state.getBlock())) return InteractionResult.FAIL;
        if(!player.isCreative()){
            for(ItemStack stack : captured){
                if(!stack.isEmpty() && !player.getInventory().add(stack)) player.drop(stack, false);
            }
        }
        feedback.run();
        return InteractionResult.SUCCESS;
    }
}
