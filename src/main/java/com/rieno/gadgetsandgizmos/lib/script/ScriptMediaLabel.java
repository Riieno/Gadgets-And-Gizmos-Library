package com.rieno.gadgetsandgizmos.lib.script;

import java.io.IOException;

// Read and rename a live removable medium; null clears its custom name
public interface ScriptMediaLabel{
    String label() throws IOException;
    void label(String value) throws IOException;
}
