package com.rieno.gadgetsandgizmos.lib.graph;

import com.rieno.gadgetsandgizmos.lib.discovery.ControllerDiscoveryNode;
import com.rieno.gadgetsandgizmos.lib.discovery.ControllerTargetMap;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Map;

// Keep independently named faces of the same block as distinct graph selections
public final class GraphTargetSelection{
    public static final String ALIASES_TAG = "DataTargetAliases";
    public static final int MAX_ALIAS_LENGTH = 64;
    private GraphTargetSelection(){}

    // An explicitly resolved empty target clears a saved binding; ordinary scalar defaults do not
    public static CompoundTag resolveBinding(@Nullable CompoundTag saved, @Nullable String runtimeType,
                                             @Nullable CompoundTag runtimePayload){
        if("target".equals(runtimeType)) return runtimePayload == null ? new CompoundTag() : runtimePayload.copy();
        if("map".equals(runtimeType)) return ControllerTargetMap.first(runtimePayload);
        return saved == null ? new CompoundTag() : saved.copy();
    }

    // Let hosts resolve scalar names while retaining Target and target-map input support
    public static CompoundTag resolveNamedBinding(@Nullable String type, @Nullable CompoundTag payload,
            java.util.function.Function<String, CompoundTag> names){
        if(("string".equals(type) || "any".equals(type)) && payload != null
                && payload.contains("Value", net.minecraft.nbt.Tag.TAG_STRING)){
            CompoundTag target = names.apply(payload.getString("Value"));
            return target == null ? new CompoundTag() : target.copy();
        }
        return resolveBinding(null, type, payload);
    }

    // Use the saved selection when no input is available and preserve explicit empty overrides
    public static CompoundTag resolveNamedBinding(@Nullable CompoundTag saved, @Nullable String type,
            @Nullable CompoundTag payload, java.util.function.Function<String, CompoundTag> names){
        if(type == null) return saved == null ? new CompoundTag() : saved.copy();
        return resolveNamedBinding(type, payload, names);
    }

    // Unwired picker defaults may contain only an id; retain their complete saved selection
    public static CompoundTag resolveDefaultBinding(@Nullable CompoundTag saved, @Nullable String type,
                                                    @Nullable CompoundTag payload){
        if("target".equals(type) && (payload == null || !payload.contains("BlockPos"))
                && saved != null && !saved.isEmpty()) return saved.copy();
        return resolveBinding(saved, type, payload);
    }

    public static ControllerDiscoveryNode withFace(ControllerDiscoveryNode target, @Nullable Direction face){
        if(face == null) return target;
        String id = target.nodeId();
        int suffix = id.lastIndexOf("/face/");
        if(suffix >= 0 && Direction.byName(id.substring(suffix + 6)) != null) id = id.substring(0, suffix);
        return new ControllerDiscoveryNode(id + "/face/" + face.getSerializedName(), target.kind(),
                target.groupId(), target.blockId(), target.label(), target.subLevelId(), target.blockPos());
    }

    // Match saved selections by their current block and face, including legacy ids
    public static @Nullable String matchingFace(Collection<ControllerDiscoveryNode> selections,
            Map<String, Direction> faces, ControllerDiscoveryNode target, @Nullable Direction face){
        return selections.stream().filter(existing -> existing.hasSameBlockTarget(target)
                        && faces.get(existing.nodeId()) == face)
                .map(ControllerDiscoveryNode::nodeId).findFirst().orElse(null);
    }

    // Detach only the metadata used to discover and resolve selected block targets
    public static CompoundTag discoveryData(CompoundTag data){
        CompoundTag selected = new CompoundTag();
        for(String key : java.util.List.of("TargetData", "SourceData", "DataTargets", "DataTargetFaces", ALIASES_TAG, "Target", "Face")){
            if(data.contains(key)) selected.put(key, data.get(key).copy());
        }
        CompoundTag defaults = data.getCompound("Defaults");
        if(defaults.contains("face")){
            CompoundTag face = new CompoundTag(); face.put("face", defaults.get("face").copy());
            selected.put("Defaults", face);
        }
        return selected;
    }

    // Native target access needs selected identity and control settings, not editor schemas or input payloads
    public static CompoundTag accessData(CompoundTag source, ControllerDiscoveryNode target){
        return accessData(source, target, java.util.List.of());
    }

    // Consumers may retain small provider settings required to resolve their native target
    public static CompoundTag accessData(CompoundTag source, ControllerDiscoveryNode target, Collection<String> settings){
        CompoundTag data = new CompoundTag();
        data.putString("Target", target.nodeId());
        data.putString("TargetLabel", target.label().isBlank() ? target.nodeId() : target.label());
        data.put("TargetData", target.toTag());
        for(String key : java.util.List.of("BindingId", "SignalValueType")){
            if(source.contains(key)) data.put(key, source.get(key).copy());
        }
        for(String key : settings){
            if(source.contains(key)) data.put(key, source.get(key).copy());
        }
        var face = source.getCompound("Defaults").get("face");
        if(face != null){
            var defaults = new CompoundTag(); defaults.put("face", face.copy()); data.put("Defaults", defaults);
        }
        return data;
    }

    public static String normalizeAlias(String alias){
        String value = alias == null ? "" : alias.strip().replaceAll("[\\p{Cntrl}]", "");
        return value.length() <= MAX_ALIAS_LENGTH ? value : value.substring(0, MAX_ALIAS_LENGTH);
    }

    // Names affect section labels without changing saved target or port ids
    public static String label(ControllerDiscoveryNode target, @Nullable Direction face, String alias){
        String value = normalizeAlias(alias);
        if(!value.isBlank()) return value;
        String name = target.label().isBlank() ? target.nodeId() : target.label();
        return face == null ? name : name + " (" + face.getSerializedName() + ")";
    }
}
