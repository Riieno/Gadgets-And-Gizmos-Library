package com.rieno.gadgetsandgizmos.lib.script;

import java.util.List;
import java.util.concurrent.CompletionStage;

// Invoke a host-owned function without sharing interpreter objects across runtime loaders
@FunctionalInterface
public interface ScriptCallable{
    CompletionStage<Object[]> invoke(List<Object> args);
}
