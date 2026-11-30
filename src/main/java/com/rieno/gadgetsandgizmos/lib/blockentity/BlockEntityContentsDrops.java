package com.rieno.gadgetsandgizmos.lib.blockentity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

// Preserve contents during transfers and release actual inventories independently of block loot
public final class BlockEntityContentsDrops{
    private static final ThreadLocal<Set<BlockEntity>> PRESERVED = new ThreadLocal<>();
    private BlockEntityContentsDrops(){}
    public static boolean isPreserved(BlockEntity entity){
        var entities = PRESERVED.get(); return entities != null && entities.contains(entity);
    }
    public static <T> T preserve(BlockEntity entity, Supplier<T> operation){
        if(entity == null) return operation.get();
        Set<BlockEntity> entities = PRESERVED.get();
        if(entities == null){ entities = Collections.newSetFromMap(new IdentityHashMap<>()); PRESERVED.set(entities); }
        boolean added = entities.add(entity);
        try{ return operation.get(); }
        finally{
            if(added) entities.remove(entity);
            if(entities.isEmpty()) PRESERVED.remove();
        }
    }
    public static List<ItemStack> drain(List<? extends IItemHandlerModifiable> inventories){
        List<ItemStack> contents = new ArrayList<>();
        for(var inventory : inventories) for(int slot = 0; slot < inventory.getSlots(); slot++){
            var stack = inventory.getStackInSlot(slot);
            if(stack.isEmpty()) continue;
            contents.add(stack.copy()); inventory.setStackInSlot(slot, ItemStack.EMPTY);
        }
        return List.copyOf(contents);
    }

    // Copy native container contents before a mounted host replaces its physical block
    public static List<ItemStack> contents(net.minecraft.world.Container container){
        List<ItemStack> contents = new ArrayList<>();
        for(int slot = 0; slot < container.getContainerSize(); slot++){
            var stack = container.getItem(slot);
            if(!stack.isEmpty()) contents.add(stack.copy());
        }
        return List.copyOf(contents);
    }
    public static void drop(Level level, BlockPos pos, List<ItemStack> contents){
        if(level.isClientSide) return;
        for(var stack : contents) if(!stack.isEmpty()) Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), stack.copy());
    }
    public static InteractionResult pickup(UseOnContext ctx, Supplier<List<ItemStack>> contents, Runnable feedback){
        if(ctx.getLevel().isClientSide) return InteractionResult.SUCCESS;
        if(!(ctx.getLevel() instanceof ServerLevel level) || ctx.getPlayer() == null) return InteractionResult.FAIL;
        var player = ctx.getPlayer(); var pos = ctx.getClickedPos();
        var entity = level.getBlockEntity(pos); var state = level.getBlockState(pos);
        var event = new BlockEvent.BreakEvent(level, pos, state, player);
        NeoForge.EVENT_BUS.post(event);
        if(event.isCanceled()) return InteractionResult.SUCCESS;
        var drops = player.isCreative() ? List.<ItemStack>of() : Block.getDrops(state, level, pos, entity, player, ctx.getItemInHand());
        if(!preserve(entity, () -> level.destroyBlock(pos, false))) return InteractionResult.FAIL;
        for(var stack : drops) give(player, stack);
        for(var stack : contents.get()) give(player, stack);
        feedback.run(); return InteractionResult.SUCCESS;
    }
    private static void give(net.minecraft.world.entity.player.Player player, ItemStack stack){
        if(!stack.isEmpty() && !player.getInventory().add(stack)) player.drop(stack, false);
    }
}
