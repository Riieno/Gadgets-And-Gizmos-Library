package com.rieno.gadgetsandgizmos.lib.control;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.rieno.gadgetsandgizmos.lib.util.ValueChangeJournal;
import com.rieno.gadgetsandgizmos.lib.view.ViewReference;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

// Share live controller state without exposing a consumer's graph or block entity classes
public interface ControlComputer extends ComputeClusterStats.Source{
    @Override default Map<String, Object> computeClusterStatistics(){ return Map.of(); }
    default BlockEntity controlBlockEntity(){ return (BlockEntity)this; }
    BlockPos getBlockPos();
    Level getLevel();
    boolean isRemoved();
    boolean isMountedOnShipControlModule();
    String getShipName();
    net.minecraft.world.level.block.state.BlockState getEmbeddedBlockState();
    int getActiveGraphRevision();
    boolean displaysShipInitializationProgress();
    int getShipInitializationProgressPercent();
    String getShipInitializationProgressStatus();
    Map<String, Long> getAccDisplayExecutionPulsesSnapshot();
    Map<UUID, String> getGogglesTrackerPairLabels();
    boolean unregisterGogglesTrackerPair(UUID pairId);
    boolean handleHudButtonInteraction(ServerPlayer player, String nodeId, String interactionId);
    boolean handleHudToggleInteraction(ServerPlayer player, String nodeId, String interactionId);

    // Borrow snapshots on the owning game thread and retain the source's change revisions
    CompoundTag controlGraph();
    ListTag controlPresentationNodes();
    Map<String, CompoundTag> controlInputs();
    Map<String, CompoundTag> controlOutputs();
    long controlValueRevision();
    ValueChangeJournal.Changes<String> controlInputChanges(long revision);
    ValueChangeJournal.Changes<String> controlOutputChanges(long revision);
    CompoundTag controlInput(String nodeId, String port);
    CompoundTag controlShipValue(String port);
    CompoundTag controlShippingData();
    boolean controlInteraction(ServerPlayer player, String nodeId, String interactionId, CompoundTag val);
    ViewReference controlCamera(CompoundTag node, CompoundTag element, Function<String, CompoundTag> values);
    void controlDisplaysDirty();
    default String wirelessIdentity(){ return getLevel().dimension().location() + ":" + getBlockPos().asLong(); }
    default ListTag portableDisplayOutputs(){ return new ListTag(); }
    default CompoundTag portableDisplayFrame(String nodeId, int width, int height){ return new CompoundTag(); }
    default CompoundTag portableDisplayControl(String nodeId, double x, double y){ return new CompoundTag(); }
    default boolean portableDisplayText(ServerPlayer player, String nodeId, double x, double y, String text){ return false; }
    default boolean portableDisplayInput(ServerPlayer player, String nodeId, String action, double x, double y, int value){ return false; }

}
