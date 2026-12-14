package com.rieno.gadgetsandgizmos.lib.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.logging.LogUtils;
import com.simibubi.create.content.redstone.thresholdSwitch.ThresholdSwitchBlock;
import com.simibubi.create.content.redstone.thresholdSwitch.ThresholdSwitchBlockEntity;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

// A broken storage capability must not make an existing threshold switch crash its chunk on every load.
@Mixin(value = ThresholdSwitchBlockEntity.class, remap = false)
public abstract class CreateThresholdSwitchMixin extends SmartBlockEntity{
    @Unique private static final Logger gadgetsngizmos$logger = LogUtils.getLogger();
    @Unique private boolean gadgetsngizmos$reading;
    @Unique private boolean gadgetsngizmos$failed;
    @Unique private long gadgetsngizmos$retryAt;
    @Unique private BlockEntity gadgetsngizmos$failedTarget;
    @Shadow public int currentMinLevel;
    @Shadow public int currentLevel;
    @Shadow public int currentMaxLevel;
    @Shadow private boolean redstoneState;
    @Shadow private boolean poweredAfterDelay;

    protected CreateThresholdSwitchMixin(BlockEntityType<?> type, BlockPos pos, BlockState state){
        super(type, pos, state);
    }

    @WrapMethod(method = "updateCurrentLevel")
    private void gadgetsngizmos$readStorage(Operation<Void> original){
        if(level == null || level.isClientSide || gadgetsngizmos$reading) return;
        BlockPos pos = worldPosition.relative(ThresholdSwitchBlock.getTargetDirection(getBlockState()));
        if(!level.isLoaded(pos)) return;
        BlockEntity target = level.getBlockEntity(pos);
        long time = level.getGameTime();
        if(gadgetsngizmos$failed && target == gadgetsngizmos$failedTarget && time < gadgetsngizmos$retryAt) return;
        int min = currentMinLevel, amount = currentLevel, max = currentMaxLevel;
        boolean powered = redstoneState, delayed = poweredAfterDelay;
        gadgetsngizmos$reading = true;
        try{
            original.call();
            gadgetsngizmos$failed = false;
            gadgetsngizmos$failedTarget = null;
        }catch(RuntimeException | StackOverflowError ex){
            currentMinLevel = min;
            currentLevel = amount;
            currentMaxLevel = max;
            redstoneState = powered;
            poweredAfterDelay = delayed;
            if(!gadgetsngizmos$failed || target != gadgetsngizmos$failedTarget){
                gadgetsngizmos$logger.error("Threshold switch at {} in {} could not read storage at {}; retaining its last valid reading and retrying in 5 seconds",
                        worldPosition, level.dimension().location(), pos, ex);
            }
            gadgetsngizmos$failed = true;
            gadgetsngizmos$failedTarget = target;
            gadgetsngizmos$retryAt = time + 100;
        }finally{
            gadgetsngizmos$reading = false;
        }
    }
}
