package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.discovery.BlockEntityMembership;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelChunk.class)
public abstract class BlockEntityMembershipMixin{
    @Inject(method = "setBlockEntity", at = @At("RETURN"))
    private void gadgetsngizmos$added(BlockEntity blockEntity, CallbackInfo ci){
        BlockEntityMembership.changed(((LevelChunk)(Object)this).getLevel());
    }

    @Inject(method = "removeBlockEntity", at = @At("RETURN"))
    private void gadgetsngizmos$removed(BlockPos pos, CallbackInfo ci){
        BlockEntityMembership.changed(((LevelChunk)(Object)this).getLevel());
    }
}
