package com.rieno.gadgetsandgizmos.lib.script;

// Expose the backing script volume through optional filesystem adapters
public interface ScriptFileStorageProvider{
    ScriptFileStorage fileStorage();
}
