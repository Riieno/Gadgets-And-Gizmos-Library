package com.rieno.gadgetsandgizmos.lib.graph;

import java.util.Map;

// Describe a host-triggered execution source without coupling it to an editor or transport.
public final class ManualPulseNode{
    private ManualPulseNode(){}
    public static GraphNodeDefinition definition(String namespace){
        return new GraphNodeDefinition(namespace + ":generate_pulse", "events", Map.of(), Map.of("exec", "exec"), false);
    }
    public static String event(String nodeId){ return "manual_pulse:" + nodeId; }
}
