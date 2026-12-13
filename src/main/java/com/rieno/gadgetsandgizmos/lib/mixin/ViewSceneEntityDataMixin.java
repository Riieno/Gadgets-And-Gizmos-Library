package com.rieno.gadgetsandgizmos.lib.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.rieno.gadgetsandgizmos.lib.view.ViewSceneStreams;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SyncedDataHolder;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// Publish native tracked data only after an actual change, without consuming vanilla's dirty flags.
@Mixin(SynchedEntityData.class)
public abstract class ViewSceneEntityDataMixin{
    @WrapOperation(method="set(Lnet/minecraft/network/syncher/EntityDataAccessor;Ljava/lang/Object;Z)V",
            at=@At(value="INVOKE",target="Lnet/minecraft/network/syncher/SyncedDataHolder;onSyncedDataUpdated(Lnet/minecraft/network/syncher/EntityDataAccessor;)V"))
    private void gadgetsngizmos$streamEntityDelta(SyncedDataHolder owner,EntityDataAccessor<?> key,Operation<Void> original){
        original.call(owner,key);
        if(owner instanceof Entity entity) ViewSceneStreams.entityDataChanged(entity,key);
    }
}
