package com.rieno.gadgetsandgizmos.lib.compat.computercraft;

import dan200.computercraft.api.filesystem.Mount;
import dan200.computercraft.core.computer.GlobalEnvironment;

import java.io.InputStream;

// Keep resource providers compatible with both versions of CC's environment contract
public interface ComputerCraftEnvironment extends GlobalEnvironment{
    // Declare legacy hooks here because newer CC versions removed them from GlobalEnvironment
    Mount createResourceMount(String domain, String path);
    InputStream createResourceFile(String domain, String path);

    default Mount getRomMount(){ return createResourceMount("computercraft", "lua/rom"); }
    default InputStream getLuaBios(){ return createResourceFile("computercraft", "lua/bios.lua"); }
}
