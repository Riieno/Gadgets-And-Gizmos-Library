package com.rieno.gadgetsandgizmos.lib.blockentity;

import net.minecraft.core.BlockPos;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;

// Share mining and tool pickup rules for blocks containing independently removable layers
public final class BlockLayerRemoval{
    private BlockLayerRemoval(){}

    // A handled break must return false from onDestroyedByPlayer to keep the remaining block
    public static boolean mine(BlockState state, Level level, BlockPos pos, Player player, boolean canHarvest){
        if(!(level.getBlockEntity(pos) instanceof RemovableBlockLayers layers) || !layers.hasRemovableLayer()) return false;
        if(level.isClientSide) return true;
        var removed = layers.removeTopLayer();
        if(removed == null) return true;
        if(canHarvest && !player.isCreative()){
            Block.popResource(level, pos, removed.component());
            player.awardStat(Stats.BLOCK_MINED.get(state.getBlock()));
            player.causeFoodExhaustion(.005F);
        }
        BlockEntityContentsDrops.drop(level, pos, removed.contents());
        return true;
    }

    // Reuse native break cancellation and return only the removed layer to the player
    public static InteractionResult pickup(UseOnContext ctx, Runnable feedback){
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        Player player = ctx.getPlayer();
        if(!(level.getBlockEntity(pos) instanceof RemovableBlockLayers layers) || !layers.hasRemovableLayer()) return InteractionResult.PASS;
        if(level.isClientSide) return InteractionResult.SUCCESS;
        if(player == null) return InteractionResult.FAIL;
        var event = new BlockEvent.BreakEvent(level, pos, level.getBlockState(pos), player);
        NeoForge.EVENT_BUS.post(event);
        if(event.isCanceled()) return InteractionResult.SUCCESS;
        var removed = layers.removeTopLayer();
        if(removed == null) return InteractionResult.FAIL;
        if(!player.isCreative()) give(player, removed.component());
        for(ItemStack stack : removed.contents()) give(player, stack);
        feedback.run();
        return InteractionResult.SUCCESS;
    }

    private static void give(Player player, ItemStack stack){
        if(!stack.isEmpty() && !player.getInventory().add(stack)) player.drop(stack, false);
    }
}
