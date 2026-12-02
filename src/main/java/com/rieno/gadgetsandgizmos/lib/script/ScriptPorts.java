package com.rieno.gadgetsandgizmos.lib.script;

import com.rieno.gadgetsandgizmos.lib.graph.GraphPortOrder;
import com.rieno.gadgetsandgizmos.lib.graph.LuaGraphNode;
import net.minecraft.nbt.CompoundTag;
import java.util.List;
import java.util.Set;

// Keep authored ports separate from ports owned by declarations in the current script
public final class ScriptPorts{
    public static final String EXEC_INPUTS = "LuaExecInputs", EXEC_OUTPUTS = "LuaExecOutputs";
    public static final String PORT = "__lua_ports";
    public static final String OWNED = "LuaDeclaredPorts";
    public static final String TRACKED = "LuaPortOwnershipTracked";
    public static final List<String> KEYS = List.of("DynamicInputs", "DynamicOutputs", EXEC_INPUTS, EXEC_OUTPUTS,
            GraphPortOrder.INPUT_ORDER, GraphPortOrder.OUTPUT_ORDER, OWNED, TRACKED);
    private ScriptPorts(){}

    public record RuntimeSchema(java.util.Map<String, String> outputs, Set<String> execInputs, Set<String> execOutputs){
        public RuntimeSchema{
            outputs = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(outputs));
            execInputs = Set.copyOf(execInputs); execOutputs = Set.copyOf(execOutputs);
        }
    }
    // Compile immutable session metadata once while hosts continue supplying live input values
    public static RuntimeSchema runtimeSchema(java.util.Map<String, String> inputs, java.util.Map<String, String> outputs){
        var data = new java.util.LinkedHashMap<String, String>();
        var inputExec = new java.util.LinkedHashSet<String>(); var outputExec = new java.util.LinkedHashSet<String>();
        inputs.forEach((port, type) -> { if("exec".equals(type)) inputExec.add(port); });
        outputs.forEach((port, type) -> {
            if("exec".equals(type)) outputExec.add(port);
            else if(!Set.of("valid", "error", "busy", LuaGraphNode.INSTANCE).contains(port)) data.put(port, type);
        });
        return new RuntimeSchema(data, inputExec, outputExec);
    }

    public static boolean programmatic(CompoundTag data, String name, boolean output, boolean execution, boolean remove, String declaration){
        // Ignore an add queued by source which has already been replaced in the host.
        if(!remove && declaration != null && !declaration.isBlank() && data.contains(LuaGraphNode.SOURCE)
                && ScriptPortDeclarations.read(data.getString(LuaGraphNode.SOURCE)).stream().noneMatch(val -> val.key().equals(declaration))) return false;
        boolean changed = change(data, name, output, execution, remove);
        String key = key(output, execution); var owned = data.getCompound(OWNED); var ports = owned.getCompound(key);
        if(remove) ports.remove(name);
        else if(changed || ports.contains(name) || declaration != null && !declaration.isBlank()) ports.putString(name, declaration == null ? "" : declaration);
        if(ports.isEmpty()) owned.remove(key); else owned.put(key, ports);
        if(owned.isEmpty()) data.remove(OWNED); else data.put(OWNED, owned);
        return changed;
    }

    // Match edited literal declarations by their call slot; computed names may still create multiple ports.
    public record Rename(String previous, String name, boolean output, boolean execution){}
    private static List<Rename> renames(List<ScriptPortDeclarations.Declaration> old, List<ScriptPortDeclarations.Declaration> next){
        var res = new java.util.ArrayList<Rename>();
        for(boolean output : List.of(false, true)) for(boolean execution : List.of(false, true)){
            var before = old.stream().filter(val -> val.output() == output && val.execution() == execution).toList();
            var after = next.stream().filter(val -> val.output() == output && val.execution() == execution).toList();
            if(before.size() != after.size()) continue;
            for(int idx = 0; idx < before.size(); idx++){
                String from = before.get(idx).name(), to = after.get(idx).name();
                if(from.isBlank() || to.isBlank() || to.length() > 64 || to.chars().anyMatch(Character::isISOControl) || from.equals(to) || before.stream().anyMatch(val -> val.name().equals(to))
                        || after.stream().anyMatch(val -> val.name().equals(from))) continue;
                res.add(new Rename(from, to, output, execution));
            }
        }
        return List.copyOf(res);
    }

    // Remove only script-owned ports whose declaration expression no longer exists
    public static boolean reconcile(CompoundTag data, String previous, String source){
        return reconcile(data, previous, source, rename -> {});
    }

    // Report successful renames so graph hosts can retain their connected wires.
    public static boolean reconcile(CompoundTag data, String previous, String source, java.util.function.Consumer<Rename> renamedPort){
        CompoundTag before = snapshot(data);
        var owned = data.getCompound(OWNED); var old = ScriptPortDeclarations.read(previous); var next = ScriptPortDeclarations.read(source);
        var renamed = renames(old, next);
        boolean changed = false;
        for(boolean output : List.of(false, true)) for(boolean execution : List.of(false, true)){
            String key = key(output, execution); var ports = data.getCompound(key); var names = owned.getCompound(key);
            for(var declaration : old) if(declaration.output() == output && declaration.execution() == execution
                    && !declaration.name().isBlank() && ports.contains(declaration.name()) && !names.contains(declaration.name()))
                names.putString(declaration.name(), declaration.key());
            if(execution) for(String name : ports.getAllKeys()) if(!names.contains(name)) names.putString(name, "");
            for(var rename : renamed){
                if(rename.output() != output || rename.execution() != execution || !names.contains(rename.previous())
                        || !ports.contains(rename.previous()) || LuaGraphNode.ports(data, output).containsKey(rename.name())) continue;
                String type = ports.getString(rename.previous());
                ports.remove(rename.previous()); ports.putString(rename.name(), type); data.put(key, ports);
                String declaration = next.stream().filter(val -> val.output() == output && val.execution() == execution && val.name().equals(rename.name()))
                        .map(ScriptPortDeclarations.Declaration::key).findFirst().orElse("");
                names.remove(rename.previous()); names.putString(rename.name(), declaration);
                for(String settings : List.of("Defaults", output ? "OutputLabels" : "InputLabels")){
                    var values = data.getCompound(settings);
                    if(values.contains(rename.previous())){
                        values.put(rename.name(), values.get(rename.previous()).copy()); values.remove(rename.previous()); data.put(settings, values);
                    }
                }
                String orderKey = output ? GraphPortOrder.OUTPUT_ORDER : GraphPortOrder.INPUT_ORDER;
                GraphPortOrder.write(data, orderKey, GraphPortOrder.read(data, orderKey).stream()
                        .map(name -> name.equals(rename.previous()) ? rename.name() : name).toList());
                changed = true;
                renamedPort.accept(rename);
            }
            for(String name : List.copyOf(names.getAllKeys())){
                String declaration = names.getString(name);
                boolean retain = next.stream().anyMatch(val -> val.output() == output && val.execution() == execution
                        && (val.key().equals(declaration) || val.name().equals(name)));
                if(!retain){ changed |= change(data, name, output, execution, true); names.remove(name); }
            }
            if(names.isEmpty()) owned.remove(key); else owned.put(key, names);
        }
        if(owned.isEmpty()) data.remove(OWNED); else data.put(OWNED, owned);
        data.putBoolean(TRACKED, true);
        return changed || !before.equals(snapshot(data));
    }

    private static String key(boolean output, boolean execution){ return execution ? output ? EXEC_OUTPUTS : EXEC_INPUTS : output ? "DynamicOutputs" : "DynamicInputs"; }

    public static boolean change(CompoundTag data, String name, boolean output, boolean execution, boolean remove){
        if(name == null || name.isBlank() || name.length() > 64 || name.chars().anyMatch(Character::isISOControl)) throw new IllegalArgumentException("Invalid script port name");
        if((output ? Set.of("valid", "error", "busy", LuaGraphNode.INSTANCE) : Set.of("name")).contains(name)) throw new IllegalArgumentException("Reserved script port name");
        String key = execution ? output ? EXEC_OUTPUTS : EXEC_INPUTS : output ? "DynamicOutputs" : "DynamicInputs";
        CompoundTag ports = data.getCompound(key);
        if(remove){
            if(!ports.contains(name)) return false;
            ports.remove(name); data.put(key, ports);
            String orderKey = output ? GraphPortOrder.OUTPUT_ORDER : GraphPortOrder.INPUT_ORDER;
            GraphPortOrder.write(data, orderKey, GraphPortOrder.read(data, orderKey).stream().filter(port -> !name.equals(port)).toList());
            return true;
        }
        var existing = LuaGraphNode.ports(data, output).get(name);
        String type = execution ? "exec" : "any";
        if(existing != null){
            if(!existing.equals(type)) throw new IllegalArgumentException("Script port name conflicts with another port");
            return false;
        }
        if(LuaGraphNode.ports(data, output).size() >= 64) throw new IllegalArgumentException("Scripts support at most 64 ports per side");
        ports.putString(name, type); data.put(key, ports);
        String orderKey = output ? GraphPortOrder.OUTPUT_ORDER : GraphPortOrder.INPUT_ORDER;
        var order = new java.util.ArrayList<>(GraphPortOrder.read(data, orderKey)); order.add(name); GraphPortOrder.write(data, orderKey, order);
        return true;
    }

    public static CompoundTag snapshot(CompoundTag data){
        CompoundTag tag = new CompoundTag();
        for(String key : KEYS) if(data.contains(key)) tag.put(key, data.get(key).copy());
        return tag;
    }

    public static void apply(CompoundTag target, CompoundTag schema){
        boolean same = true;
        for(String key : KEYS) if(!java.util.Objects.equals(target.get(key), schema.get(key))){ same = false; break; }
        if(same) return;
        if(target.contains(LuaGraphNode.SOURCE)){
            var current = ScriptPortDeclarations.read(target.getString(LuaGraphNode.SOURCE));
            var owned = schema.getCompound(OWNED);
            for(boolean output : List.of(false, true)) for(boolean execution : List.of(false, true)){
                var names = owned.getCompound(key(output, execution));
                for(String name : names.getAllKeys()){
                    String declaration = names.getString(name);
                    if(!declaration.isBlank() && current.stream().noneMatch(val -> val.output() == output && val.execution() == execution
                            && (val.key().equals(declaration) || val.name().equals(name)))) return;
                }
            }
        }
        for(String key : KEYS){
            if(schema.contains(key)) target.put(key, schema.get(key).copy()); else target.remove(key);
        }
    }
}
