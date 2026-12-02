package com.rieno.gadgetsandgizmos.lib.mixin;

import com.rieno.gadgetsandgizmos.lib.physics.SubLevelGravityApi;
import com.rieno.gadgetsandgizmos.lib.geometry.OrientationTransition;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Let normal entity tracking deliver gravity changes to the wearer and observing clients
@Mixin(Entity.class)
public abstract class SubLevelGravityEntityMixin implements SubLevelGravityApi.Access{
    @Unique private static final EntityDataAccessor<CompoundTag> gadgetsngizmos$gravity =
            SynchedEntityData.defineId(Entity.class, EntityDataSerializers.COMPOUND_TAG);
    @Unique private final Quaterniond gadgetsngizmos$lastGravityOrientation = new Quaterniond();
    @Unique private final OrientationTransition gadgetsngizmos$gravityTransition = new OrientationTransition(SubLevelGravityApi.TRANSITION_TICKS);

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/syncher/SynchedEntityData$Builder;build()Lnet/minecraft/network/syncher/SynchedEntityData;"))
    private SynchedEntityData gadgetsngizmos$defineGravity(SynchedEntityData.Builder builder, Operation<SynchedEntityData> original){
        builder.define(gadgetsngizmos$gravity, new CompoundTag());
        return original.call(builder);
    }

    @Override public @Nullable SubLevelGravityApi.Frame gravityFrame(){
        CompoundTag tag = ((Entity) (Object) this).getEntityData().get(gadgetsngizmos$gravity);
        return tag.hasUUID("Body") ? new SubLevelGravityApi.Frame(tag.getUUID("Body"),
                new Vec3(tag.getDouble("UpX"), tag.getDouble("UpY"), tag.getDouble("UpZ"))) : null;
    }

    @Override public void gravityFrame(@Nullable SubLevelGravityApi.Frame frame){
        CompoundTag tag = new CompoundTag();
        if(frame != null){
            tag.putUUID("Body", frame.subLevelId());
            tag.putDouble("UpX", frame.localUp().x);
            tag.putDouble("UpY", frame.localUp().y);
            tag.putDouble("UpZ", frame.localUp().z);
        }
        ((Entity) (Object) this).getEntityData().set(gadgetsngizmos$gravity, tag);
    }

    @Override public Quaterniond lastGravityOrientation(){ return gadgetsngizmos$lastGravityOrientation; }
    @Override public OrientationTransition gravityTransition(){ return gadgetsngizmos$gravityTransition; }

    @Inject(method = "applyGravity", at = @At("HEAD"), cancellable = true)
    private void gadgetsngizmos$entityGravity(CallbackInfo ci){
        Entity entity = (Entity) (Object) this;
        if(entity instanceof LivingEntity || !SubLevelGravityApi.isActive(entity)) return;
        double gravity = entity.getGravity();
        if(gravity != 0) entity.setDeltaMovement(entity.getDeltaMovement().add(SubLevelGravityApi.down(entity).scale(gravity)));
        ci.cancel();
    }
}
