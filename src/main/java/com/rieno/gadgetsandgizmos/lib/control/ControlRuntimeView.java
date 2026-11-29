package com.rieno.gadgetsandgizmos.lib.control;

import com.rieno.gadgetsandgizmos.lib.util.MappedValueView;
import com.rieno.gadgetsandgizmos.lib.util.RevisionSnapshotCache;
import com.rieno.gadgetsandgizmos.lib.util.ValueChangeJournal;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

// Adapt a foreign controller's borrowed state to the caller's graph value types
public final class ControlRuntimeView<N, V>{
    private final ControlComputer controller;
    private final Function<CompoundTag, N> readNode;
    private final Function<CompoundTag, V> readValue;
    private final RevisionSnapshotCache<List<N>> nodes = new RevisionSnapshotCache<>();

    public ControlRuntimeView(ControlComputer controller, Function<CompoundTag, N> readNode, Function<CompoundTag, V> readValue){
        this.controller = java.util.Objects.requireNonNull(controller);
        this.readNode = java.util.Objects.requireNonNull(readNode);
        this.readValue = java.util.Objects.requireNonNull(readValue);
    }

    public List<N> presentationNodes(){
        ListTag tag = controller.controlPresentationNodes();
        return nodes.get(tag, controller.getActiveGraphRevision(), () -> tag.stream()
                .map(raw -> readNode.apply((CompoundTag)raw)).toList());
    }
    public Map<String, V> liveInputsView(){ return new MappedValueView<>(controller.controlInputs(), readValue); }
    public Map<String, V> liveOutputsView(){ return new MappedValueView<>(controller.controlOutputs(), readValue); }
    public long liveValueRevision(){ return controller.controlValueRevision(); }
    public ValueChangeJournal.Changes<String> inputChangesSince(long revision){ return controller.controlInputChanges(revision); }
    public ValueChangeJournal.Changes<String> outputChangesSince(long revision){ return controller.controlOutputChanges(revision); }
}
