package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.world.level.block.entity.BlockEntity;

// Let controllers discover and publish to displays supplied by any compatible consumer
public interface ControlDisplay{
    net.minecraft.core.BlockPos getBlockPos();
    net.minecraft.world.level.Level getLevel();
    net.minecraft.world.level.block.state.BlockState getBlockState();
    default BlockEntity displayBlockEntity(){ return (BlockEntity)this; }
    ControlDisplay networkRoot();
    String displayMode();
    void setDisplayMode(String mode);
    net.minecraft.nbt.CompoundTag displayFrame();
    default int networkWidth(){ return 1; }
    default int networkHeight(){ return 1; }
    default int surfacePixelWidth(){ return networkWidth() * com.rieno.gadgetsandgizmos.lib.display.DisplaySurfaceLayout.PIXELS_PER_BLOCK - 2 * com.rieno.gadgetsandgizmos.lib.display.DisplaySurfaceLayout.BORDER_PIXELS; }
    default int surfacePixelHeight(){ return networkHeight() * com.rieno.gadgetsandgizmos.lib.display.DisplaySurfaceLayout.PIXELS_PER_BLOCK - 2 * com.rieno.gadgetsandgizmos.lib.display.DisplaySurfaceLayout.BORDER_PIXELS; }
    default int contentPixelHeight(){ return surfacePixelHeight(); }
    // Preserve the physical display owner's preview format and complete surface geometry
    default net.minecraft.nbt.CompoundTag previewFrame(){
        var root = networkRoot(); if(root == null) root = this;
        var frame = new net.minecraft.nbt.CompoundTag();
        String owner = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(root.getBlockState().getBlock()).getNamespace();
        frame.putString("Format", owner + ":acc_display");
        frame.put("Target", com.rieno.gadgetsandgizmos.lib.view.ViewReference.of(root.displayBlockEntity()).toTag());
        frame.putLong("Position", root.getBlockPos().asLong());
        frame.put("BlockState", net.minecraft.nbt.NbtUtils.writeBlockState(root.getBlockState()));
        frame.putInt("BlocksWide", root.networkWidth()); frame.putInt("BlocksHigh", root.networkHeight());
        frame.putInt("Width", root.surfacePixelWidth()); frame.putInt("Height", root.surfacePixelHeight());
        frame.put("Content", root.displayFrame().copy()); return frame;
    }

    // Consumers retain their own player checks and input handling
    default boolean submitPreviewInput(net.minecraft.server.level.ServerPlayer player, String action, double x, double y, int val){ return false; }
    boolean interact(net.minecraft.world.entity.player.Player player, net.minecraft.world.phys.BlockHitResult hit, int mouseButton);
    boolean isRemoved();
    void receiveControllerChanges(ControlComputer sender);
    void releaseController(ControlComputer sender);
    void invalidateControllerGraph(ControlComputer sender);
}
