package com.rieno.gadgetsandgizmos.lib.mixin;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.rieno.gadgetsandgizmos.lib.compat.PhysicsStaffPowerHooks;
import com.rieno.gadgetsandgizmos.lib.compat.PhysicsStaffInteractionGuard;
import com.rieno.gadgetsandgizmos.lib.compat.PhysicsStaffPowerTracker;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffAction;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffItem;
import dev.simulated_team.simulated.content.physics_staff.PhysicsStaffServerHandler;
import dev.simulated_team.simulated.network.packets.physics_staff.PhysicsStaffActionPacket;
import foundry.veil.api.network.handler.PacketContext;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Check protected targets and power before Simulated Physics Staff actions run
@Mixin(PhysicsStaffActionPacket.class)
public abstract class SimulatedPhysicsStaffActionPacketMixin {
    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                            DEFAULTS
                                                       #################
                                                           Variables
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Current action
    @Shadow
    protected PhysicsStaffAction action;

    // Current sub-level
    @Shadow
    protected java.util.UUID subLevel;

    // Current location
    @Shadow
    protected Vector3d location;

    // Tracks whether this was locked before toggle
    @Unique
    private boolean gadgetsngizmos$wasLockedBeforeToggle;

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           Functions
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Accept actual staff subclasses in the shared validator added after Simulated 1.3.0
    @Inject(method = "validateWorthyness", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void gadgetsngizmos$acceptStaffExtensions(@Coerce Object context, Player player,
                                                        CallbackInfoReturnable<Boolean> callbackInfo) {
        if(PhysicsStaffPowerHooks.isHoldingPhysicsStaff(player)){
            callbackInfo.setReturnValue(true);
        }
    }

    // Older versions validate inside handle instead of using the shared validator
    @WrapOperation(method = "handle", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemStack;is(Lnet/minecraft/core/Holder;)Z"), require = 0)
    private boolean gadgetsngizmos$acceptLegacyStaffExtension(ItemStack stack, Holder<?> expected, Operation<Boolean> original){
        return original.call(stack, expected) || expected.value() instanceof PhysicsStaffItem && PhysicsStaffPowerHooks.isPhysicsStaff(stack);
    }

    // Consume the air for powered lock
    @Inject(method = "handle", at = @At("HEAD"), cancellable = true)
    private void gadgetsngizmos$consumeAirForPoweredLock(@Coerce Object context, CallbackInfo callbackInfo) {
        Player player = extractPlayer(context);
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }

        // Queued cleanup may arrive after switching slots or placing the staff in its anchor
        if (action == PhysicsStaffAction.STOP_DRAG || !PhysicsStaffPowerHooks.isHoldingPhysicsStaff(serverPlayer)) {
            PhysicsStaffPowerTracker.get(serverPlayer.server)
                    .clearActiveDrag(serverPlayer.getUUID());
            PhysicsStaffServerHandler.get((ServerLevel)serverPlayer.level()).stopDragging(serverPlayer.getUUID());
            callbackInfo.cancel();
            return;
        }

        boolean holdingPoweredStaff = PhysicsStaffPowerHooks.isHoldingPoweredPhysicsStaff(serverPlayer);

        if (action != PhysicsStaffAction.STOP_DRAG) {
            boolean isMovementAction = action == PhysicsStaffAction.START_DRAG;
            boolean targetAuthorized = isMovementAction
                    ? PhysicsStaffInteractionGuard.authorizeMovementTarget(serverPlayer, subLevel)
                    : PhysicsStaffInteractionGuard.authorizeTarget(serverPlayer, subLevel);
            if (!targetAuthorized) {
                PhysicsStaffPowerTracker.get(serverPlayer.server).clearActiveDrag(serverPlayer.getUUID());
                PhysicsStaffServerHandler.get((ServerLevel) serverPlayer.level())
                        .stopDragging(serverPlayer.getUUID());
                callbackInfo.cancel();
                return;
            }
        }

        if (!holdingPoweredStaff) {
            return;
        }

        ServerLevel level = (ServerLevel) serverPlayer.level();
        if (action == PhysicsStaffAction.LOCK) {
            gadgetsngizmos$wasLockedBeforeToggle = PhysicsStaffPowerTracker.isLocked(level, subLevel);
        }

        if (!PhysicsStaffPowerHooks.authorizeAction(serverPlayer, true)) {
            callbackInfo.cancel();
            return;
        }

    }

    // Track the powered staff locks
    @Inject(method = "handle", at = @At("TAIL"))
    private void gadgetsngizmos$trackPoweredStaffLocks(@Coerce Object context, CallbackInfo callbackInfo) {
        if (action != PhysicsStaffAction.LOCK) {
            return;
        }

        Player player = extractPlayer(context);
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }

        java.util.UUID staffId = PhysicsStaffPowerHooks.getCurrentPoweredStaffId(serverPlayer);
        if (staffId == null) {
            return;
        }

        PhysicsStaffPowerTracker.get(serverPlayer.server)
                .onLockToggled((ServerLevel) serverPlayer.level(), serverPlayer, staffId, subLevel, gadgetsngizmos$wasLockedBeforeToggle);
    }

    // Call the public interface even when the network implementation class is not public
    private static Player extractPlayer(Object ctx){
        return ctx instanceof PacketContext context ? context.player() : null;
    }
}
