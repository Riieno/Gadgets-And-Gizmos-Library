package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.discovery.SubLevelActorLookup;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Use Sable's live actor map for exact block-entity lookups
@Mixin(LevelPlot.class)
public abstract class SableLevelPlotActorLookupMixin implements SubLevelActorLookup{
    @Shadow(remap = false) @Final
    protected Object2ObjectOpenHashMap<BlockPos, BlockEntitySubLevelActor> blockEntityActors;
    @Shadow(remap = false) @Final
    private dev.ryanhcode.sable.sublevel.SubLevel subLevel;

    @Inject(method = "onBlockChange", at = @At("RETURN"), remap = false)
    private void gadgetsngizmos$actorChanged(BlockPos pos, net.minecraft.world.level.block.state.BlockState state, CallbackInfo ci){
        com.rieno.gadgetsandgizmos.lib.discovery.SubLevelBlockEntityCollector.invalidate(subLevel);
    }

    @Override
    public @Nullable BlockEntity gadgetsngizmos$actorBlockEntity(BlockPos pos){
        Object actor = blockEntityActors.get(pos);
        return actor instanceof BlockEntity blockEntity ? blockEntity : null;
    }
}
