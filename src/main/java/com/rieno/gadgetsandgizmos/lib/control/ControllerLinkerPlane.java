package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.core.Direction;

// Share face signals across linker planes supplied by compatible consumers
public interface ControllerLinkerPlane{
    default net.minecraft.world.level.block.entity.BlockEntity planeBlockEntity(){ return (net.minecraft.world.level.block.entity.BlockEntity)this; }
    String planeMode(Direction face);
    void setPlaneMode(Direction face, String mode);
    boolean hasPlane(Direction face);
    void removePlane(Direction face);
    boolean clearSource(String sourceId);
    void tick();
    void setOutputSignal(Direction face, String sourceId, int strength);
    int getOutputSignal(Direction face);
    int sampleInputSignal(Direction face);
}
