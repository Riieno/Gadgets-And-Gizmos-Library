package com.rieno.gadgetsandgizmos.lib.compat.computercraft;

import com.rieno.gadgetsandgizmos.lib.script.ScriptFileStorage;
import com.rieno.gadgetsandgizmos.lib.script.ScriptEmptyStorage;
import dan200.computercraft.api.ComputerCraftAPI;
import net.minecraft.server.MinecraftServer;

// Use CC's merged ROM resource mount so addon templates follow the same mount rules as computers
public final class ComputerCraftRomStorage{
    private ComputerCraftRomStorage(){}
    public static ScriptFileStorage create(MinecraftServer server){
        var mount = ComputerCraftAPI.createResourceMount(server, "computercraft", "lua/rom");
        return mount == null ? new ScriptEmptyStorage() : new ComputerCraftMountStorage(mount);
    }
}
