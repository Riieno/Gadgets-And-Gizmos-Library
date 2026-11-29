package com.rieno.gadgetsandgizmos.lib.mixin;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.rieno.gadgetsandgizmos.lib.control.WheelMountControl;
import com.rieno.gadgetsandgizmos.lib.physics.WheelMountTerrainRaycast;
import com.rieno.gadgetsandgizmos.lib.control.IDirectControlReceiver;
import com.rieno.gadgetsandgizmos.lib.scm.ScmControlAxes;
import com.rieno.gadgetsandgizmos.lib.physics.SableAssemblyTopologyCache;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Locale;

// Route Wheel Mount Direct Control through the shared direct-control API
@Mixin(targets = "dev.ryanhcode.offroad.content.blocks.wheel_mount.WheelMountBlockEntity")
public abstract class WheelMountControlMixin extends SmartBlockEntity
        implements IDirectControlReceiver, WheelMountControl, WheelMountTerrainRaycast {

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                            DEFAULTS
                                                       #################
                                                           Variables
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Last server steering signal
    @Shadow
    private int lastServerSteeringSignal;

    // Last server steering signal left
    @Shadow
    private int lastServerSteeringSignalLeft;

    // Last server steering signal right
    @Shadow
    private int lastServerSteeringSignalRight;

    // Current queued force pos
    @Shadow
    @Final
    private Vector3d queuedForcePos;

    // Current queued force
    @Shadow
    @Final
    private Vector3d queuedForce;

    // Current left override
    @Unique
    private float ct$leftOverride;
    // Current right override
    @Unique
    private float ct$rightOverride;
    // Current brake override
    @Unique
    private float ct$brakeOverride;
    // Current physical samples
    @Unique
    private long ct$physicalSamples;
    // Current cumulative impulse x
    @Unique
    private double ct$cumulativeImpulseX;
    // Current cumulative impulse y
    @Unique
    private double ct$cumulativeImpulseY;
    // Current cumulative impulse z
    @Unique
    private double ct$cumulativeImpulseZ;
    // Current physical sample position x
    @Unique
    private double ct$physicalSamplePositionX;
    // Current physical sample position y
    @Unique
    private double ct$physicalSamplePositionY;
    // Current physical sample position z
    @Unique
    private double ct$physicalSamplePositionZ;
    // Cached connected assembly used to keep suspension terrain casts off the mounting vehicle
    @Unique
    private final SableAssemblyTopologyCache ct$wheelMountTerrainTopology =
            new SableAssemblyTopologyCache();

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        PRELOAD / SETUP
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Initialize the wheel mount direct control
    protected WheelMountControlMixin(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           Functions
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Apply the direct controller signal
    @Override
    public void applyDirectControllerSignal(String channelId, float val) {
        String channel = channelId == null ? "" : channelId.toLowerCase(Locale.ROOT);
        float clamped = Mth.clamp(val, 0.0f, 1.0f);

        if (channel.contains("yaw_left") || channel.contains("roll_left") || channel.contains("strafe_left")
                || channel.endsWith("_left") || channel.equals("left")) {
            ct$leftOverride = clamped;
        } else if (channel.contains("yaw_right") || channel.contains("roll_right") || channel.contains("strafe_right")
                || channel.endsWith("_right") || channel.equals("right")) {
            ct$rightOverride = clamped;
        } else if (channel.contains("brake") || channel.contains("throttle_down") || channel.contains("lift_down")
                || channel.equals("brake")) {
            ct$brakeOverride = clamped;
        }

        if (level != null && !level.isClientSide) {
            setChanged();
            sendData();
        }
    }

    // Inject the steering signal
    @Inject(method = "getSteeringSignal", at = @At("RETURN"), cancellable = true)
    private void ct$injectSteeringSignal(CallbackInfoReturnable<Integer> cir) {
        if (level == null || level.isClientSide) {
            return;
        }

        int left = Math.max(lastServerSteeringSignalLeft, ScmControlAxes.steeringSignal(ct$leftOverride, 15));
        int right = Math.max(lastServerSteeringSignalRight, ScmControlAxes.steeringSignal(ct$rightOverride, 15));
        int blended = left - right;

        boolean changed = blended != lastServerSteeringSignal
                || left != lastServerSteeringSignalLeft
                || right != lastServerSteeringSignalRight;

        lastServerSteeringSignal = blended;
        lastServerSteeringSignalLeft = left;
        lastServerSteeringSignalRight = right;

        if (changed) {

            sendData();
        }

        cir.setReturnValue(blended);
    }

        // Get the redirect tick brake signal
        @WrapOperation(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;getSignal(Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)I"
            ),
            require = 0
    )
    private int ct$redirectTickBrakeSignal(Level level, BlockPos pos, Direction direction, Operation<Integer> original) {
        int vanilla = original.call(level, pos, direction);
        return Math.max(vanilla, ct$toRedstone(ct$brakeOverride));
    }

        // Get the redirect physics brake signal
        @WrapOperation(
            method = "sable$physicsTick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;getSignal(Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)I"
            ),
            require = 0
    )
    private int ct$redirectPhysicsBrakeSignal(Level level, BlockPos pos, Direction direction, Operation<Integer> original) {
        int vanilla = original.call(level, pos, direction);
        return Math.max(vanilla, ct$toRedstone(ct$brakeOverride));
    }

    // Keep the suspension from treating its connected bearing assembly as terrain
    @WrapOperation(
            method = "computeMaxExtensionToTerrain",
            at = @At(
                    value = "INVOKE",
                    target = "Ldev/ryanhcode/sable/mixinterface/clip_overwrite/ClipContextExtension;sable$setIgnoredSubLevel(Ldev/ryanhcode/sable/sublevel/SubLevel;)V",
                    remap = false
            ),
            require = 1,
            remap = false
    )
    private void ct$ignoreConnectedAssemblyTerrain(
            ClipContextExtension context, SubLevel wheelSubLevel
    , Operation<Void> original) {
        ct$configureWheelMountTerrainCast(context, wheelSubLevel);
    }

    // Capture the physical wheel impulse
    @Inject(
            method = "sable$physicsTick",
            at = @At(
                    value = "INVOKE",
                    target = "Ldev/ryanhcode/sable/api/physics/force/ForceTotal;applyImpulseAtPoint(Ldev/ryanhcode/sable/sublevel/ServerSubLevel;Lorg/joml/Vector3dc;Lorg/joml/Vector3dc;)V",
                    shift = At.Shift.AFTER,
                    remap = false
            ),
            require = 0
    )
    private synchronized void ct$capturePhysicalWheelImpulse(
            ServerSubLevel subLevel,
            RigidBodyHandle handle,
            double timeStep,
            CallbackInfo ci
    ) {
        ct$physicalSamplePositionX = queuedForcePos.x;
        ct$physicalSamplePositionY = queuedForcePos.y;
        ct$physicalSamplePositionZ = queuedForcePos.z;
        ct$cumulativeImpulseX += queuedForce.x;
        ct$cumulativeImpulseY += queuedForce.y;
        ct$cumulativeImpulseZ += queuedForce.z;
        ct$physicalSamples++;
    }

    // Convert the wheel mount direct control to redstone
    private static int ct$toRedstone(float val) {
        return Mth.clamp(Mth.ceil(val * 15.0f), 0, 15);
    }

    // Get the terrain topology cache
    @Override
    public SableAssemblyTopologyCache ct$getWheelMountTerrainTopology() {
        return ct$wheelMountTerrainTopology;
    }

    // Get the left override
    @Override
    public float ct$getLeftOverride() {
        return ct$leftOverride;
    }

    // Get the right override
    @Override
    public float ct$getRightOverride() {
        return ct$rightOverride;
    }

    // Get the brake override
    @Override
    public float ct$getBrakeOverride() {
        return ct$brakeOverride;
    }

    // Get the effective steering signal
    @Override
    public int ct$getEffectiveSteeringSignal() {
        return lastServerSteeringSignal;
    }

    // Set the direct inputs
    @Override
    public void ct$setDirectInputs(float left, float right, float brake) {
        ct$leftOverride = Mth.clamp(left, 0.0f, 1.0f);
        ct$rightOverride = Mth.clamp(right, 0.0f, 1.0f);
        ct$brakeOverride = Mth.clamp(brake, 0.0f, 1.0f);
        if (level != null && !level.isClientSide) {
            setChanged();
            sendData();
        }
    }

    // Get the physical sample
    @Override
    public synchronized PhysicalSample ct$getPhysicalSample() {
        return new PhysicalSample(
                ct$physicalSamples,
                new Vec3(ct$physicalSamplePositionX,
                        ct$physicalSamplePositionY,
                        ct$physicalSamplePositionZ),
                new Vec3(ct$cumulativeImpulseX,
                        ct$cumulativeImpulseY,
                        ct$cumulativeImpulseZ));
    }
}
