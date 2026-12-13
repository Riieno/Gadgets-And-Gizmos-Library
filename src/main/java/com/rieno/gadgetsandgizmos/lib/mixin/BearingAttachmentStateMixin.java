package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.kinetics.BearingAttachments;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Include upgrade state in Create's persistence and client update packets
@Mixin(SmartBlockEntity.class)
public abstract class BearingAttachmentStateMixin{
    @Inject(method = "write", at = @At("TAIL"), remap = false)
    private void gadgetsngizmos$write(CompoundTag tag, HolderLookup.Provider provider, boolean clientPacket, CallbackInfo ci){
        var target = (BlockEntity)(Object)this;
        if(BearingAttachments.supported(target) || target.getPersistentData().contains(BearingAttachments.DATA_KEY))
            tag.put(BearingAttachments.DATA_KEY, BearingAttachments.state(target).copy());
    }
    @Inject(method = "read", at = @At("TAIL"), remap = false)
    private void gadgetsngizmos$read(CompoundTag tag, HolderLookup.Provider provider, boolean clientPacket, CallbackInfo ci){
        var target = (BlockEntity)(Object)this;
        boolean anchored = BearingAttachments.linkAnchored(target);
        if(tag.contains(BearingAttachments.DATA_KEY)) target.getPersistentData().put(BearingAttachments.DATA_KEY, tag.getCompound(BearingAttachments.DATA_KEY).copy());
        if(clientPacket && anchored != BearingAttachments.linkAnchored(target) && target.getLevel() != null){
            target.requestModelDataUpdate();
            target.getLevel().sendBlockUpdated(target.getBlockPos(), target.getBlockState(), target.getBlockState(), 3);
        }
    }
    @Inject(method = "tick", at = @At("TAIL"), remap = false)
    private void gadgetsngizmos$tick(CallbackInfo ci){ BearingAttachments.tick((BlockEntity)(Object)this); }
    @Inject(method = "invalidate", at = @At("HEAD"), remap = false)
    private void gadgetsngizmos$release(CallbackInfo ci){ BearingAttachments.release((BlockEntity)(Object)this); }
}
