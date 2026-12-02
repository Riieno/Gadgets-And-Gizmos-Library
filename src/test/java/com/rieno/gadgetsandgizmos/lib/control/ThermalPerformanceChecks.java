package com.rieno.gadgetsandgizmos.lib.control;

import com.rieno.gadgetsandgizmos.lib.graph.*;
import com.rieno.gadgetsandgizmos.lib.script.*;
import net.minecraft.nbt.*;
import java.util.*;
import java.sql.*;
import java.lang.reflect.*;

// Verify schema deltas, alias resolution and durable source deduplication against their complete representations
public final class ThermalPerformanceChecks{
    private static int checks;
    private static volatile Object sink;
    public static void main(String[] args) throws Exception{
        validation(); aliases(); sources(); bindings(); thermalReference();
        System.out.println("Thermal performance checks passed: " + checks);
    }
    private static void thermalReference(){
        var steam = ComputeCooling.BoilerSettings.DEFAULT;
        check(ComputeCooling.boilerSignal(39.9, steam) == -1 && ComputeCooling.boilerSignal(40, steam) == 0
                && ComputeCooling.boilerSignal(42.5, steam) == .5 && ComputeCooling.boilerSignal(45, steam) == 1,
                "Boiler signal retains startup and gradual heat output");
        check(ComputeCooling.boilerSignal(46, steam) == ComputeCooling.boilerSignal(74.99, steam)
                && ComputeCooling.boilerSignal(75, steam) == 2 && ComputeCooling.boilerSignal(100, steam) == 2,
                "Temperature changes within heated and seething plateaus do not trigger boiler rescans");
        for(var output : List.of(new ComputeCooling.BoilerSettings(40, 75, 90), new ComputeCooling.BoilerSettings(40, 45, 75), new ComputeCooling.BoilerSettings(50, 65, 100))){
            var source = (ComputeOverclocking.Source)Proxy.newProxyInstance(ThermalPerformanceChecks.class.getClassLoader(), new Class<?>[]{ComputeOverclocking.Source.class}, (proxy, method, args) -> {
                if(method.getName().equals("boilerSettings")) return output;
                if(method.isDefault()) return InvocationHandler.invokeDefault(proxy, method, args);
                return null;
            });
            check(source.boilerCoolingSettings().equals(ComputeCooling.BoilerSettings.TRANSFER_REFERENCE), "Steam output settings cannot alter the runtime boiler cooling curve");
            for(double temperature : new double[]{20, 40, 43, 45, 55, 65, 74, 75, 80, 86, 103}){
                double previous = ComputeCooling.tankCooling(temperature, true, true, ComputeCooling.Settings.DEFAULT, new ComputeCooling.BoilerSettings(40, 75, 90));
                check(previous == ComputeCooling.tankCooling(temperature, true, true, ComputeCooling.Settings.DEFAULT, source.boilerCoolingSettings()),
                        "Lowered steam thresholds preserve prior heat extraction throughout warm-up and hot operation");
            }
            check(ComputeThermalState.temperatureEnergyCost(86, source.temperatureFeAtSeething(), source.temperatureFeReference())
                    == ComputeThermalState.temperatureEnergyCost(86, 9500, 90), "Boiler steam changes cannot alter thermal power demand");
        }
        check(ComputeThermalState.cpuHeatMultiplier(60, 4, 2.5, 40, 80) == 3.25,
                "CPU heat transition temperatures remain independently configurable");
    }
    public static final class Binding implements ScriptPeripheralBinding{
        final int value; boolean dynamic;
        public Binding(int value, boolean dynamic){ this.value = value; this.dynamic = dynamic; }
        public String getType(){ return "check"; }
        @ScriptFunctionBinding({"value", "alias"}) public int value(){ return value; }
        @Override public void bindMethods(ScriptMethods methods){ if(dynamic) methods.bind("dynamic", args -> new Object[]{value}); }
    }
    private static void bindings() throws Exception{
        var first = new Binding(1, true); var second = new Binding(2, false);
        var a = new ScriptMethods().bind(first); var b = new ScriptMethods().bind(second);
        check(a.call("value", List.of())[0].equals(1) && b.call("alias", List.of())[0].equals(2), "Cached method descriptors bind to each live device instance");
        check(a.names().contains("dynamic") && !b.names().contains("dynamic"), "Conditional explicit methods are rebound for each discovery");
        second.dynamic = true; check(new ScriptMethods().bind(second).call("dynamic", List.of())[0].equals(2), "Live device capability changes retain their bindings");
        check(a.call("getApiVersion", List.of())[0].equals(2), "Inherited annotated API methods remain available");
        check(!a.names().contains("getClass"), "Descriptor caching does not expose unannotated reflection");
    }
    private static String previousValidation(CompoundTag data){
        if(data.getString(LuaGraphNode.SOURCE).length() > LuaScripts.MAX_SOURCE_LENGTH) return "Script exceeds 32768 characters";
        for(boolean output : List.of(false, true)){
            var ports = data.getCompound(output ? "DynamicOutputs" : "DynamicInputs");
            if(ports.size() > 64 - (output ? 4 : 1)) return "Scripts support at most 64 ports per side";
            for(String port : ports.getAllKeys()){
                if(port.isBlank() || port.length() > 64 || port.chars().anyMatch(Character::isISOControl)) return "Invalid script port name";
                if((output ? Set.of("valid", "error", "busy", LuaGraphNode.INSTANCE) : Set.of("name")).contains(port)) return "Script port '" + port + "' is reserved";
                if(!ScriptNodePorts.TYPES.contains(ports.getString(port))) return "Unsupported type for script port '" + port + "'";
            }
            if(LuaGraphNode.ports(data, output).size() > 64) return "Scripts support at most 64 ports per side";
        }
        return ScriptExecPorts.validate(new ScriptExecPorts.Ports(List.copyOf(data.getCompound(ScriptPorts.EXEC_INPUTS).getAllKeys()),
                List.copyOf(data.getCompound(ScriptPorts.EXEC_OUTPUTS).getAllKeys())), data.getCompound("DynamicInputs").getAllKeys(), data.getCompound("DynamicOutputs").getAllKeys());
    }
    private static void validation(){
        var random = new Random(71623); var cache = new LuaGraphNode.ValidationCache();
        for(int iteration = 0; iteration < 800; iteration++){
            var data = new CompoundTag(); data.putString(LuaGraphNode.SOURCE, "return " + iteration);
            for(boolean output : List.of(false, true)){
                var ports = new CompoundTag(); var exec = new CompoundTag();
                int count = random.nextInt(68);
                for(int idx = 0; idx < count; idx++) ports.putString("port" + idx, "any");
                for(int idx = 0; idx < random.nextInt(8); idx++) exec.putString("exec" + idx, "exec");
                if(iteration % 7 == 0) exec.putString("port0", "exec");
                if(iteration % 11 == 0) ports.putString(output ? "valid" : "name", "any");
                if(iteration % 13 == 0) ports.putString("invalid", "unsupported");
                if(iteration % 17 == 0) ports.putString("control\u0001", "any");
                data.put(output ? "DynamicOutputs" : "DynamicInputs", ports); data.put(output ? ScriptPorts.EXEC_OUTPUTS : ScriptPorts.EXEC_INPUTS, exec);
            }
            var original = data.copy(); String expected = previousValidation(data);
            check(expected.equals(LuaGraphNode.validation(data)) && expected.equals(cache.validate(data)), "Port validation retains limit, collision and invalid-name behavior");
            check(data.equals(original), "Validation does not mutate authored or runtime port data");
        }
        var data = new CompoundTag(); var inputs = new CompoundTag(); inputs.putString("value", "number"); data.put("DynamicInputs", inputs);
        check(cache.validate(data).isEmpty(), "A valid schema replaces cached errors");
        inputs.putString("name", "number"); check(!cache.validate(data).isEmpty(), "In-place schema edits invalidate cached validity");
        inputs.remove("name"); check(cache.validate(data).isEmpty(), "Removing an invalid port recovers immediately");
        data.putString(LuaGraphNode.SOURCE, "x".repeat(LuaScripts.MAX_SOURCE_LENGTH + 1)); check(!cache.validate(data).isEmpty(), "Source changes invalidate the cache independently");
        data.putString(LuaGraphNode.SOURCE, "return 1"); cache.validate(data);
        var inputsSchema = new LinkedHashMap<>(Map.of("value", "number", "run", "exec"));
        var outputSchema = new LinkedHashMap<>(Map.of("value", "number", "valid", "boolean", "done", "exec"));
        var runtime = ScriptPorts.runtimeSchema(inputsSchema, outputSchema); inputsSchema.clear(); outputSchema.clear();
        check(runtime.outputs().equals(Map.of("value", "number")) && runtime.execInputs().equals(Set.of("run")) && runtime.execOutputs().equals(Set.of("done")), "Session metadata is detached and preserves data and execution ports");
        var bean = (com.sun.management.ThreadMXBean)java.lang.management.ManagementFactory.getThreadMXBean();
        for(int idx = 0; idx < 3000; idx++){ sink = previousValidation(data); sink = cache.validate(data); }
        long start = bean.getThreadAllocatedBytes(Thread.currentThread().threadId());
        for(int idx = 0; idx < 2000; idx++) sink = previousValidation(data);
        long previous = bean.getThreadAllocatedBytes(Thread.currentThread().threadId()) - start;
        start = bean.getThreadAllocatedBytes(Thread.currentThread().threadId());
        for(int idx = 0; idx < 2000; idx++) sink = cache.validate(data);
        long next = bean.getThreadAllocatedBytes(Thread.currentThread().threadId()) - start;
        check(next < previous / 10, "Stable schema validation avoids rebuilding maps and execution sets");
        System.out.println("Stable Lua validation allocation: " + previous / 2000 + " -> " + next / 2000 + " bytes/call");
    }
    private static void aliases(){
        GraphNodeNamespaceAliases.register("check_owner", "check_legacy"); GraphNodeNamespaceAliases.register("check_owner", "minecraft");
        var registered = new HashSet<>(Set.of("check_owner:node"));
        for(String id : Arrays.asList(null, "", "node", ":node", "minecraft:node", "check_legacy:node", "check_owner:node", "unrelated:node", "check_legacy:missing", "check_legacy:invalid space", "check_legacy:node:extra")){
            var parsed = net.minecraft.resources.ResourceLocation.tryParse(id == null ? "" : id);
            String expected = parsed != null && Set.of("check_legacy", "minecraft").contains(parsed.getNamespace()) && registered.contains("check_owner:" + parsed.getPath()) ? "check_owner:" + parsed.getPath() : id;
            check(Objects.equals(GraphNodeNamespaceAliases.resolve(id, "check_owner", registered::contains), expected), "Alias resolution preserves defaults, invalid IDs and registry membership");
        }
        registered.clear(); check(GraphNodeNamespaceAliases.resolve("check_legacy:node", "check_owner", registered::contains).equals("check_legacy:node"), "Changing the runtime registry cannot leave alias lookup stale");
    }
    private static void sources() throws Exception{
        try(var actual = com.rieno.gadgetsandgizmos.lib.database.SqliteConnections.connect("jdbc:sqlite::memory:")){
            int[] inserts = {0};
            var connection = (Connection)Proxy.newProxyInstance(ThermalPerformanceChecks.class.getClassLoader(), new Class<?>[]{Connection.class}, (proxy, method, args) -> {
                try{
                    Object result = method.invoke(actual, args);
                    if(method.getName().equals("prepareStatement") && ((String)args[0]).startsWith("INSERT INTO performance_sources ")){
                        var prepared = (PreparedStatement)result;
                        return Proxy.newProxyInstance(ThermalPerformanceChecks.class.getClassLoader(), new Class<?>[]{PreparedStatement.class}, (p, m, a) -> {
                            if(m.getName().equals("executeUpdate")) inserts[0]++;
                            try{ return m.invoke(prepared, a); }catch(InvocationTargetException ex){ throw ex.getCause(); }
                        });
                    }
                    return result;
                }catch(InvocationTargetException ex){ throw ex.getCause(); }
            });
            var store = new ScriptSourceStore("performance_sources", LuaGraphNode.SOURCE, "SourceRef"); store.initialize(connection);
            var document = new CompoundTag(); var list = new ListTag(); String id = UUID.randomUUID().toString();
            for(int idx = 0; idx < 64; idx++){ var node = new CompoundTag(); node.putString(ScriptFunction.REFERENCE, id); node.putString(LuaGraphNode.SOURCE, "return 42"); list.add(node); }
            document.put("Nodes", list); var original = document.copy();
            var separated = store.separate(connection, "controller", "one", "active", document);
            check(inserts[0] == 1 && store.hydrate(connection, "controller", "one", "active", separated).equals(original), "Repeated instances insert one durable source and hydrate exactly");
            inserts[0] = 0; store.separate(connection, "controller", "one", "active", document);
            check(inserts[0] == 0 && document.equals(original), "Unchanged saves execute no redundant source inserts and preserve source documents");
            list.getCompound(0).putString(LuaGraphNode.SOURCE, "return 43");
            inserts[0] = 0; separated = store.separate(connection, "controller", "one", "active", document);
            check(inserts[0] == 1 && store.hydrate(connection, "controller", "one", "active", separated).equals(document), "Edited and historical sources remain independently recoverable");
            document.put("Nodes", new ListTag()); store.separate(connection, "controller", "one", "active", document);
            try(var query = actual.createStatement(); var rows = query.executeQuery("SELECT count(*) FROM performance_sources WHERE graph_role='active'")){
                rows.next(); check(rows.getInt(1) == 0, "Removed source references are pruned");
            }
            actual.setAutoCommit(false); store.separate(connection, "controller", "one", "active", original); actual.rollback(); actual.setAutoCommit(true);
            inserts[0] = 0; store.separate(connection, "controller", "one", "active", original);
            check(inserts[0] == 1, "Rolled-back writes cannot poison the next save's source cache");
            store.separate(connection, "controller", "one", "history", original);
            check(store.hydrate(connection, "controller", "one", "active", store.separate(connection, "controller", "one", "active", original)).equals(original), "Roles remain isolated while preserving existing reference IDs");
        }
    }
    private static void check(boolean valid, String message){ if(!valid) throw new AssertionError(message); checks++; }
}
