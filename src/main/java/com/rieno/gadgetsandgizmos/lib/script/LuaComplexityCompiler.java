package com.rieno.gadgetsandgizmos.lib.script;

import com.rieno.gadgetsandgizmos.lib.control.SimulatedComputeProfiler;

// Retain the private runtime entry point for callers using the original complexity API
public final class LuaComplexityCompiler implements java.util.function.Function<String, SimulatedComputeProfiler.LuaComplexity>{
    public LuaComplexityCompiler(){}
    @Override public SimulatedComputeProfiler.LuaComplexity apply(String source){ return SimulatedComputeProfiler.luaComplexity(source); }
}
