package com.rieno.gadgetsandgizmos.lib.compat.computercraft;

import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.shared.computer.core.ServerContext;
import net.minecraft.server.MinecraftServer;

import java.util.LinkedHashMap;
import java.util.Map;

// Include dynamic, annotated and composed peripheral method receivers
public final class ComputerCraftPeripheralMethods{
    private ComputerCraftPeripheralMethods(){}
    public static Map<String, ComputerCraftPeripheralHub.Method> bind(MinecraftServer server, IPeripheral peripheral){
        Map<String, ComputerCraftPeripheralHub.Method> methods = new LinkedHashMap<>();
        ServerContext.get(server).peripheralMethods().forEachMethod(peripheral, (receiver, name, method, info) ->
                methods.put(name, (target, computer, ctx, args) -> method.apply(receiver, ctx, computer, args)));
        return methods;
    }
}
