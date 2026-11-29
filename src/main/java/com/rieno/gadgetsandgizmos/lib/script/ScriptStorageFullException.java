package com.rieno.gadgetsandgizmos.lib.script;

import java.io.IOException;

// Identify quota failures without relying on translated error text
public final class ScriptStorageFullException extends IOException{
    public ScriptStorageFullException(long required, long available){
        super("Not enough free space: need " + required + " bytes, " + Math.max(0, available) + " bytes available");
    }
}
