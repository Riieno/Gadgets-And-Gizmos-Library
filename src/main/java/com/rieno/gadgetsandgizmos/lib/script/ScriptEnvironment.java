package com.rieno.gadgetsandgizmos.lib.script;

import java.util.Map;

// Supply optional APIs and native modules as bounded data and asynchronous callables
public record ScriptEnvironment(Map<String, Object> globals, Map<String, Object> modules){
    public static final ScriptEnvironment EMPTY = new ScriptEnvironment(Map.of(), Map.of());
    public ScriptEnvironment{ globals = Map.copyOf(globals); modules = Map.copyOf(modules); }
}
