package com.rieno.gadgetsandgizmos.lib.compat.computercraft;

import com.rieno.gadgetsandgizmos.lib.control.ComputeResources;
import dan200.computercraft.api.peripheral.IPeripheral;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

// Publish portable media through the same native hub used by linked physical disk drives
public final class ComputeDriveTarget{
    private ComputeDriveTarget(){}
    public static ComputerCraftPeripheralHub.Target of(ComputeResources.Volume volume, String path){
        String id = "compute_" + volume.id().toString().replace("-", "");
        IPeripheral peripheral = new IPeripheral(){
            @Override public String getType(){ return "drive"; }
            @Override public Object getTarget(){ return volume.id(); }
            @Override public boolean equals(IPeripheral other){ return other != null && volume.id().equals(other.getTarget()); }
        };
        var bindings = ComputeResources.driveMethods(volume, path);
        Map<String, ComputerCraftPeripheralHub.Method> methods = new LinkedHashMap<>();
        for(String name : bindings.names()) methods.put(name, (target, computer, context, args) -> {
            Object[] values = args.getAll();
            return context.executeMainThreadTask(() -> {
                try{ return bindings.call(name, java.util.Arrays.asList(values)); }
                catch(Exception ex){ throw new dan200.computercraft.api.lua.LuaException(ex.getMessage()); }
            });
        });
        return new ComputerCraftPeripheralHub.Target(id, peripheral, methods, Set.of(id, path), Set.of(id));
    }
}
