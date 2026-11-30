package com.rieno.gadgetsandgizmos.lib.script;

import com.rieno.gadgetsandgizmos.lib.graph.GraphPortOrder;
import com.rieno.gadgetsandgizmos.lib.graph.GraphValue;
import com.rieno.gadgetsandgizmos.lib.graph.LuaGraphNode;
import net.minecraft.nbt.CompoundTag;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class ScriptPortChecks{
    private static int checks;
    private ScriptPortChecks(){}
    public static void main(String[] args){
        for(boolean output : List.of(false, true)) for(boolean execution : List.of(false, true)) typing(output, execution);
        String sameLine = "node.addInputPort(\"a\"); node.addInputPort(\"b\")";
        check(ScriptPortDeclarations.at(sameLine, 1, false, false, "b").equals(ScriptPortDeclarations.read(sameLine).get(1).key()),
                "Declarations on the same source line retain their own ownership");
        var data = new CompoundTag();
        ScriptPorts.change(data, "manual", false, false, false);
        data.putBoolean(ScriptPorts.TRACKED, true);
        ScriptPorts.reconcile(data, "node.addInputPort(\"scripted\")", "node.addInputPort(\"renamed\")");
        check(data.getCompound("DynamicInputs").contains("manual"), "Source edits preserve manually authored ports");
        String dynamic = "for _, name in ipairs({\"left\",\"right\"}) do node.addInputPort(name) end";
        String declaration = ScriptPortDeclarations.at(dynamic, 1, false, false, "left");
        ScriptPorts.programmatic(data, "left", false, false, false, declaration);
        ScriptPorts.programmatic(data, "right", false, false, false, declaration);
        ScriptPorts.reconcile(data, dynamic, dynamic + "\n-- edited comment");
        check(data.getCompound("DynamicInputs").contains("left") && data.getCompound("DynamicInputs").contains("right"), "Computed declarations retain multiple runtime names");
        var seeded = new CompoundTag();
        ScriptPorts.change(seeded, "throt", false, false, false);
        seeded.putBoolean(ScriptPorts.TRACKED, true);
        String seededSource = "node.addInputPort(\"throt\")";
        ScriptPorts.programmatic(seeded, "throt", false, false, false, ScriptPortDeclarations.read(seededSource).getFirst().key());
        check(seeded.getCompound(ScriptPorts.OWNED).getCompound("DynamicInputs").contains("throt"),
                "A declaration claims a port seeded by the runtime schema");
        ScriptPorts.reconcile(seeded, seededSource, "node.addInputPort(\"throttle\")");
        ScriptPorts.programmatic(seeded, "throttle", false, false, false, ScriptPortDeclarations.read("node.addInputPort(\"throttle\")").getFirst().key());
        check(seeded.getCompound("DynamicInputs").getAllKeys().equals(Set.of("throttle")), "Runtime-seeded port edits cannot accumulate old names");
        var literal = new CompoundTag();
        String before = "node.addInputPort(\"a\")\nnode.addInputPort(\"b\")";
        for(var item : ScriptPortDeclarations.read(before)) ScriptPorts.programmatic(literal, item.name(), false, false, false, item.key());
        ScriptPorts.reconcile(literal, before, "node.addInputPort(\"b\")");
        check(literal.getCompound("DynamicInputs").getAllKeys().equals(Set.of("b")), "Deleting a declaration does not rename a sibling");
        check(ScriptPortDeclarations.read("node.addInputPort(tostring(1))").size() == 1, "Nested declaration arguments are parsed completely");
        ScriptPorts.reconcile(literal, "node.addInputPort(\"b\")", "node.addInputPort(\"name\")");
        check(!literal.getCompound("DynamicInputs").contains("name"), "Renames cannot create reserved ports");
        var current = new CompoundTag();
        current.putString(LuaGraphNode.SOURCE, "node.addInputPort(\"throttle\")");
        ScriptPorts.programmatic(current, "throttle", false, false, false, ScriptPortDeclarations.read(current.getString(LuaGraphNode.SOURCE)).getFirst().key());
        String oldDeclaration = ScriptPortDeclarations.read(seededSource).getFirst().key();
        ScriptPorts.programmatic(current, "throt", false, false, false, oldDeclaration);
        check(current.getCompound("DynamicInputs").getAllKeys().equals(Set.of("throttle")), "Queued additions from old source are ignored");
        var stale = new CompoundTag(); ScriptPorts.programmatic(stale, "throt", false, false, false, oldDeclaration);
        ScriptPorts.apply(current, ScriptPorts.snapshot(stale));
        check(current.getCompound("DynamicInputs").getAllKeys().equals(Set.of("throttle")), "Delayed schema snapshots cannot restore obsolete declarations");
        var legacy = stale.copy(); legacy.remove(ScriptPorts.OWNED); legacy.putBoolean(ScriptPorts.TRACKED, true);
        ScriptPorts.reconcile(legacy, seededSource, "node.addInputPort(\"throttle\")");
        check(legacy.getCompound("DynamicInputs").getAllKeys().equals(Set.of("throttle")), "Source declarations repair lost ownership on existing ports");
        System.out.println("Script port checks passed: " + checks);
    }
    private static void typing(boolean output, boolean execution){
        var data = new CompoundTag();
        String method = execution ? output ? "addExecOut" : "addExecIn" : output ? "addOutputPort" : "addInputPort";
        String key = execution ? output ? ScriptPorts.EXEC_OUTPUTS : ScriptPorts.EXEC_INPUTS : output ? "DynamicOutputs" : "DynamicInputs";
        UUID id = UUID.randomUUID();
        var engine = new LuaJEngine(id);
        String previous = "";
        try{
            for(int length = 1; length <= "throttle".length(); length++){
                String name = "throttle".substring(0, length), source = "node." + method + "(\"" + name + "\")";
                var renamed = new ArrayList<ScriptPorts.Rename>();
                ScriptPorts.reconcile(data, previous, source, renamed::add);
                if(length > 1) check(renamed.size() == 1 && renamed.getFirst().name().equals(name), "An edited declaration keeps its port instance");
                if(length > 1) check(data.getCompound("Defaults").getString(name).equals("configured"), "Configured values follow each intermediate rename");
                Map<String, GraphValue> inputs = new LinkedHashMap<>();
                data.getCompound("DynamicInputs").getAllKeys().forEach(port -> inputs.put(port, new GraphValue("string", "")));
                Map<String, String> outputs = new LinkedHashMap<>();
                data.getCompound("DynamicOutputs").getAllKeys().forEach(port -> outputs.put(port, "any"));
                engine.register(new ScriptRequest(id, length, source, inputs, outputs, true,
                        Set.copyOf(data.getCompound(ScriptPorts.EXEC_INPUTS).getAllKeys()), Set.copyOf(data.getCompound(ScriptPorts.EXEC_OUTPUTS).getAllKeys())));
                boolean completed = false;
                for(int tick = 0; tick < 500 && !completed; tick++){
                    engine.tick();
                    for(var change = engine.pollPort(); change != null; change = engine.pollPort())
                        ScriptPorts.programmatic(data, change.name(), change.output(), change.execution(), change.remove(), change.declaration());
                    for(var result = engine.poll(); result != null; result = engine.poll()){
                        check(result.valid(), "Typed source executes: " + result.error());
                        completed |= result.executed();
                    }
                }
                check(completed, "Edited source completes in the preview interpreter");
                check(data.getCompound(key).getAllKeys().equals(Set.of(name)), "Typing a name leaves exactly one declared port");
                check(GraphPortOrder.read(data, output ? GraphPortOrder.OUTPUT_ORDER : GraphPortOrder.INPUT_ORDER).equals(List.of(name)), "Renaming preserves one port order entry");
                var defaults = new CompoundTag(); defaults.putString(name, "configured"); data.put("Defaults", defaults);
                previous = source;
            }
            check(data.getCompound("Defaults").getString("throttle").equals("configured"), "Renaming retains configured port values");
            ScriptPorts.reconcile(data, previous, "");
            check(data.getCompound(key).isEmpty(), "Deleting a declaration removes its owned port");
        }finally{ engine.close(); }
    }
    private static void check(boolean valid, String message){ checks++; if(!valid) throw new AssertionError(message); }
}
