package com.rieno.gadgetsandgizmos.lib.graph;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

// Compose stable graph ports and labelled sections for one or more data targets
public final class GraphTargetPortLayout {
    /*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        PRELOAD / SETUP
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

    // Initialize the target port layout helpers
    private GraphTargetPortLayout() {
    }

    /*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                           FUNCTIONS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

    // Build a stable port layout for the supplied targets
    public static Layout compose(Collection<Target> targets, boolean mergeLikePorts) {
        return compose(targets, mergeLikePorts, Map.of());
    }

    // Preserve generated port names while target reference ids change
    public static Layout compose(Collection<Target> targets, boolean mergeLikePorts, Map<String, String> stableTargetIds){
        return compose(targets, mergeLikePorts, stableTargetIds, Set.of());
    }

    // Keep selected source ports independent even when other matching ports are merged
    public static Layout compose(Collection<Target> targets, boolean mergeLikePorts,
                                 Map<String, String> stableTargetIds, Set<String> targetSpecificPorts){
        List<Target> values = targets == null ? List.of() : targets.stream()
                .filter(target -> target != null && !target.id().isBlank())
                .toList();
        Map<String, String> ports = new LinkedHashMap<>();
        Map<String, String> labels = new LinkedHashMap<>();
        Map<String, List<String>> options = new LinkedHashMap<>();
        Map<String, List<Binding>> bindings = new LinkedHashMap<>();
        List<Section> sections = new ArrayList<>();
        Map<String, String> merged = new LinkedHashMap<>();
        List<String> mergedPorts = new ArrayList<>();

        for (Target target : values) {
            String targetKey = key(stableTargetIds == null ? target.id() : stableTargetIds.getOrDefault(target.id(), target.id()));
            String sectionId = "target_" + targetKey;
            List<String> entries = new ArrayList<>();
            for (Port port : target.ports()) {
                if (port == null || port.id().isBlank() || port.type().isBlank()) {
                    continue;
                }
                String label = port.label().isBlank() ? port.id() : port.label();
                String portId;
                boolean mergePort = mergeLikePorts && (targetSpecificPorts == null || !targetSpecificPorts.contains(port.id()));
                if (mergePort) {
                    String mergeKey = normalize(label);
                    portId = merged.computeIfAbsent(mergeKey, ignored -> "merged_" + key(label));
                } else {
                    portId = sectionId + "__" + key(port.id());
                }
                ports.putIfAbsent(portId, port.type());
                labels.putIfAbsent(portId, label);
                if (!bindings.containsKey(portId)) {
                    if (!port.options().isEmpty()) options.put(portId, port.options());
                } else if (mergeLikePorts) {
                    List<String> current = options.get(portId);
                    if (current != null) {
                        if (port.options().isEmpty()) options.remove(portId);
                        else {
                            List<String> shared = current.stream().filter(port.options()::contains).toList();
                            if (shared.isEmpty()) options.remove(portId);
                            else options.put(portId, shared);
                        }
                    }
                }
                bindings.computeIfAbsent(portId, ignored -> new ArrayList<>())
                        .add(new Binding(target.id(), port.id()));
                if(mergePort){
                    if(!mergedPorts.contains(portId)) mergedPorts.add(portId);
                }else entries.add(portId);
            }
            if (!mergeLikePorts || !entries.isEmpty()) {
                sections.add(new Section(sectionId, target.label().isBlank() ? target.id() : target.label(), entries));
            }
        }
        if (mergeLikePorts && !mergedPorts.isEmpty()) {
            sections.add(new Section("merged", "Merged Ports", mergedPorts));
        }
        return new Layout(ports, labels, options, bindings, sections);
    }

    // Store one selectable graph target schema
    public record Target(String id, String label, Collection<Port> ports) {
        // Normalize one target schema
        public Target {
            id = id == null ? "" : id.strip();
            label = label == null ? "" : label.strip();
            ports = List.copyOf(ports == null ? List.of() : ports);
        }
        public net.minecraft.nbt.CompoundTag toTag(){
            var tag = new net.minecraft.nbt.CompoundTag(); tag.putString("Id", id); tag.putString("Label", label);
            var entries = new net.minecraft.nbt.ListTag();
            for(var port : ports){
                var entry = new net.minecraft.nbt.CompoundTag(); entry.putString("Id", port.id()); entry.putString("Label", port.label()); entry.putString("Type", port.type());
                var options = new net.minecraft.nbt.ListTag(); port.options().forEach(value -> options.add(net.minecraft.nbt.StringTag.valueOf(value))); entry.put("Options", options); entries.add(entry);
            }
            tag.put("Ports", entries); return tag;
        }
        public static Target fromTag(net.minecraft.nbt.CompoundTag tag){
            var ports = new ArrayList<Port>();
            for(var raw : tag.getList("Ports", net.minecraft.nbt.Tag.TAG_COMPOUND)){
                var entry = (net.minecraft.nbt.CompoundTag)raw;
                ports.add(new Port(entry.getString("Id"), entry.getString("Label"), entry.getString("Type"),
                        entry.getList("Options", net.minecraft.nbt.Tag.TAG_STRING).stream().map(net.minecraft.nbt.Tag::getAsString).toList()));
            }
            return new Target(tag.getString("Id"), tag.getString("Label"), ports);
        }
    }

    // Store one target data port
    public record Port(String id, String label, String type, List<String> options) {
        public Port(String id, String label, String type) {
            this(id, label, type, List.of());
        }

        // Normalize one target port
        public Port {
            id = id == null ? "" : id.strip();
            label = label == null ? "" : label.strip();
            type = type == null ? "" : type.strip();
            options = List.copyOf(options == null ? List.of() : options);
        }
    }

    // Map one composed graph port back to a target data port
    public record Binding(String targetId, String portId) {
        // Normalize one binding
        public Binding {
            targetId = targetId == null ? "" : targetId.strip();
            portId = portId == null ? "" : portId.strip();
        }
    }

    // Store one labelled collapsible port section
    public record Section(String id, String label, List<String> ports) {
        // Normalize one section
        public Section {
            id = id == null ? "" : id.strip();
            label = label == null ? "" : label.strip();
            ports = List.copyOf(ports == null ? List.of() : ports);
        }
    }

    // Expose the composed target ports without implementation-specific state
    public record Layout(Map<String, String> ports, Map<String, String> labels,
                         Map<String, List<String>> options,
                         Map<String, List<Binding>> bindings, List<Section> sections) {
        public Layout(Map<String, String> ports, Map<String, String> labels,
                      Map<String, List<Binding>> bindings, List<Section> sections) {
            this(ports, labels, Map.of(), bindings, sections);
        }

        // Make every returned collection stable and read-only
        public Layout {
            ports = Collections.unmodifiableMap(new LinkedHashMap<>(ports == null ? Map.of() : ports));
            labels = Collections.unmodifiableMap(new LinkedHashMap<>(labels == null ? Map.of() : labels));
            Map<String, List<String>> copiedOptions = new LinkedHashMap<>();
            if (options != null) {
                options.forEach((port, entries) -> copiedOptions.put(port,
                        List.copyOf(entries == null ? List.of() : entries)));
            }
            options = Collections.unmodifiableMap(copiedOptions);
            Map<String, List<Binding>> copiedBindings = new LinkedHashMap<>();
            if (bindings != null) {
                bindings.forEach((port, entries) -> copiedBindings.put(port,
                        List.copyOf(entries == null ? List.of() : entries)));
            }
            bindings = Collections.unmodifiableMap(copiedBindings);
            sections = List.copyOf(sections == null ? List.of() : sections);
        }
    }

    // Convert one persisted id into a safe stable graph-port fragment
    private static String key(String value) {
        String normalized = normalize(value);
        StringBuilder result = new StringBuilder();
        for (int index = 0; index < normalized.length(); index++) {
            char character = normalized.charAt(index);
            if (character >= 'a' && character <= 'z' || character >= '0' && character <= '9') {
                result.append(character);
            } else {
                result.append('_').append(Integer.toHexString(character));
            }
        }
        return result.isEmpty() ? "port" : result.toString();
    }

    // Normalize one user-facing value for stable matching
    private static String normalize(String value) {
        return value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
    }
}
