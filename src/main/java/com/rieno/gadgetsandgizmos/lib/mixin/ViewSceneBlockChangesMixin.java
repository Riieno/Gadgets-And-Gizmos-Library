package com.rieno.gadgetsandgizmos.lib.mixin;
import com.rieno.gadgetsandgizmos.lib.view.ViewSceneStreams;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
// Publish only changed blocks to existing camera subscriptions, including native flag-2 writes.
@Mixin(LevelChunk.class)
public abstract class ViewSceneBlockChangesMixin{
    @Inject(method="setBlockState",at=@At("RETURN"))
    private void gadgetsngizmos$streamDelta(BlockPos pos,BlockState state,boolean moved,CallbackInfoReturnable<BlockState> result){
        if(result.getReturnValue()!=null && result.getReturnValue()!=state)
            ViewSceneStreams.changed(((LevelChunk)(Object)this).getLevel(),pos);
    }
}
