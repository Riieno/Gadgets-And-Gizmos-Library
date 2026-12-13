package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

// Supply Offroad's ordinary side and top redstone inputs without modifying wheel or suspension code
public final class NativeWheelMountControl implements WheelMountControl{
    private final BlockEntity target;
    private static final String SOURCE = "gadgetsngizmos:wheel_control";
    private static final java.util.Map<BlockEntity, java.lang.ref.WeakReference<NativeWheelMountControl>> CONTROLS =
            new java.util.WeakHashMap<>();

    public NativeWheelMountControl(BlockEntity target){ this.target = java.util.Objects.requireNonNull(target); }
    public BlockEntity target(){ return target; }

    static synchronized NativeWheelMountControl of(Object value){
        if(!supports(value)) return null;
        var target = (BlockEntity)value;
        var existing = CONTROLS.get(target);
        var control = existing == null ? null : existing.get();
        if(control == null){
            control = new NativeWheelMountControl(target);
            CONTROLS.put(target, new java.lang.ref.WeakReference<>(control));
        }
        return control;
    }

    public static boolean supports(Object value){
        return value instanceof BlockEntity target && target.getClass().getName()
                .equals("dev.ryanhcode.offroad.content.blocks.wheel_mount.WheelMountBlockEntity");
    }

    @Override public void ct$setDirectInputs(float left, float right, float brake){
        if(target.getLevel() == null || target.getLevel().isClientSide) return;
        Direction facing = target.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);
        write(facing.getClockWise(), left);
        write(facing.getCounterClockWise(), right);
        write(Direction.UP, brake);
    }

    private void write(Direction side, float value){
        int signal = Float.isFinite(value) ? Math.round(Math.clamp(value, 0, 1) * 15) : 0;
        BlockSignalOverrides.setSignal(target.getLevel(), target.getBlockPos().relative(side), side, SOURCE, signal);
    }

    private float read(Direction side){
        if(target.getLevel() == null) return 0;
        return BlockSignalOverrides.sourceSignal(target.getLevel(), null, target.getBlockPos().relative(side), side, SOURCE) / 15.0F;
    }

    private Direction facing(){ return target.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING); }
    @Override public float ct$getLeftOverride(){ return read(facing().getClockWise()); }
    @Override public float ct$getRightOverride(){ return read(facing().getCounterClockWise()); }
    @Override public float ct$getBrakeOverride(){ return read(Direction.UP); }
    @Override public int ct$getEffectiveSteeringSignal(){
        return target.getLevel() == null ? 0 : target.getLevel().getSignal(target.getBlockPos().relative(facing().getClockWise()), facing().getClockWise())
                - target.getLevel().getSignal(target.getBlockPos().relative(facing().getCounterClockWise()), facing().getCounterClockWise());
    }
    @Override public PhysicalSample ct$getPhysicalSample(){ return new PhysicalSample(0, Vec3.ZERO, Vec3.ZERO); }
}
