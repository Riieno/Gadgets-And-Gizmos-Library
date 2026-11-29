package com.rieno.gadgetsandgizmos.lib.compat.computercraft;

import dan200.computercraft.api.component.ComputerComponent;
import dan200.computercraft.api.lua.IComputerSystem;
import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.core.apis.ComputerAccess;
import dan200.computercraft.core.apis.IAPIEnvironment;
import dan200.computercraft.core.computer.ApiLifecycle;
import dan200.computercraft.core.computer.Computer;
import dan200.computercraft.impl.ApiFactories;
import dan200.computercraft.shared.computer.core.ServerComputer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.List;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

// Give headless computers the same registered addon APIs and mount lifecycle as native computers
public final class ComputerCraftAddonApis{
    private ComputerCraftAddonApis(){}

    // Install once before turning the computer on; suppliers must track its current location
    public static List<String> install(Computer computer, Supplier<ServerLevel> level, Supplier<BlockPos> position){
        return install(computer, level, position, name -> {});
    }

    public static List<String> install(Computer computer, Supplier<ServerLevel> level, Supplier<BlockPos> position,
                                       java.util.function.Consumer<String> modules){
        Objects.requireNonNull(computer, "computer");
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(position, "position");
        var names = new LinkedHashSet<String>();
        for(var factory : ApiFactories.getAll()){
            var access = new Access(computer.getAPIEnvironment(), level, position);
            var api = factory.create(access);
            if(api == null) continue;
            access.active = true;
            computer.addApi(api, access);
            java.util.Collections.addAll(names, api.getNames());
            if(api.getModuleName() != null) modules.accept(api.getModuleName());
        }
        return List.copyOf(names);
    }

    private static final class Access extends ComputerAccess implements IComputerSystem, ApiLifecycle{
        private final IAPIEnvironment environment;
        private final Supplier<ServerLevel> level;
        private final Supplier<BlockPos> position;
        private boolean active;

        private Access(IAPIEnvironment environment, Supplier<ServerLevel> level, Supplier<BlockPos> position){
            super(environment);
            this.environment = environment; this.level = level; this.position = position;
        }

        @Override public ServerLevel getLevel(){
            if(!active) throw new IllegalStateException("Cannot access level when constructing the API");
            return level.get();
        }
        @Override public BlockPos getPosition(){
            if(!active) throw new IllegalStateException("Cannot access position when constructing the API");
            return position.get();
        }
        @Override public String getLabel(){ return environment.getLabel(); }
        @Override public String getAttachmentName(){ return "computer"; }
        @Override public Map<String, IPeripheral> getAvailablePeripherals(){ return Map.of(); }
        @Override public IPeripheral getAvailablePeripheral(String name){ return null; }
        @Override @SuppressWarnings("unchecked") public <T> T getComponent(ComputerComponent<T> component){
            return component == ServerComputer.METRICS ? (T)environment.metrics() : null;
        }
        @Override public void shutdown(){ unmountAll(); }
    }
}
