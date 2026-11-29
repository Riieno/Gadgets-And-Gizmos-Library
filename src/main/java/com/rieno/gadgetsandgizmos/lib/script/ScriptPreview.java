package com.rieno.gadgetsandgizmos.lib.script;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.rieno.gadgetsandgizmos.lib.graph.GraphValue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

// Run scripts locally in an isolated preview, such as a tutorial sandbox, with stand-in peripherals whose calls do nothing
public final class ScriptPreview implements AutoCloseable{
    private final ScriptSessions sessions = new ScriptSessions(id -> LuaJRuntimes.create(id, new Host()));
    private volatile List<ScriptPeripheral> peripherals = List.of();

    // Receive what the previewed scripts publish; called on the thread that ticks the preview
    public interface Listener{
        default void completed(String key, ScriptResult res){}
        default void pulsed(String key, ScriptExecPulse pulse){}
        default void ports(String key, ScriptPortChange change){}
        default void outputs(String key, ScriptOutputChange change){}
    }

    // Peripherals scripts can wrap; their methods return nothing and affect nothing
    public void peripherals(List<ScriptPeripheral> list){ peripherals = list == null ? List.of() : List.copyOf(list); }

    // Start or update one script; changed source restarts it, changed inputs reach the running script
    public boolean run(String key, String source, Map<String, GraphValue> inputs, Map<String, String> outputs,
                       Set<String> execInputs, Set<String> execOutputs){
        return sessions.register(key, source, inputs, outputs, true, execInputs, execOutputs);
    }

    // Deliver an execution pulse to a script's execEvent.on handler, when that handler is free
    public boolean pulse(String key, String port){ return sessions.pulse(key, port); }

    // Advance every script and report its results, pulses, port declarations and output changes
    public void tick(Listener listener){
        sessions.tick(listener::completed, listener::pulsed, listener::ports, listener::outputs);
    }

    public boolean busy(String key){ return sessions.busy(key); }
    public GraphValue output(String key, String name){ return sessions.output(key, name); }
    public ScriptTerminal terminal(String key){ return sessions.terminal(key); }

    // Stop scripts that are no longer previewed
    public void retain(Set<String> keys){ sessions.retain(keys); }

    @Override public void close(){ sessions.close(); }

    // Offer the preview peripherals by name, type and alias without reaching any real block
    private final class Host implements ScriptHost{
        @Override public List<ScriptDevice> devices(){
            return peripherals.stream().map(val -> new ScriptDevice(val.name(), val.type(), Set.of(val.type()), Set.copyOf(val.aliases()),
                    Set.copyOf(val.references()), Set.copyOf(val.methods()))).toList();
        }

        @Override public Object[] call(String name, String method, List<Object> args) throws Exception{
            var device = peripherals.stream().filter(val -> val.name().equals(name) || val.aliases().contains(name)).findFirst().orElse(null);
            if(device == null) throw new ScriptException("Peripheral is unavailable: " + name);
            if(!device.methods().contains(method)) throw new ScriptException("No such method " + method + " on " + name
                    + (device.methods().isEmpty() ? "" : "; available: " + device.methods().stream().collect(Collectors.joining(", "))));
            return new Object[0];
        }
    }
}
