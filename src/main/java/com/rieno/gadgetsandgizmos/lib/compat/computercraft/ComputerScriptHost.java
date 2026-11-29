package com.rieno.gadgetsandgizmos.lib.compat.computercraft;

import com.rieno.gadgetsandgizmos.lib.script.ScriptTerminal;
import dan200.computercraft.api.peripheral.IPeripheral;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

// Supply world access and peripherals without exposing a consuming mod's block entities
public interface ComputerScriptHost{
    MinecraftServer server();
    Level level();
    Vec3 worldPosition();
    IPeripheral peripheral();
    default java.util.List<com.rieno.gadgetsandgizmos.lib.control.ComputeResources.Volume> media() throws java.io.IOException{ return java.util.List.of(); }
    boolean canAccess(ServerPlayer player);
    void publishMonitor(String name, UUID session, ScriptTerminal frame);
}
