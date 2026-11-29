package com.rieno.gadgetsandgizmos.lib.lifecycle;

import com.mojang.logging.LogUtils;
import com.rieno.gadgetsandgizmos.lib.GadgetsNGizmosLibrary;
import com.rieno.gadgetsandgizmos.lib.compat.OptionalSubscriber;
import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

// Close resources on their owning server thread before worlds and optional services stop
@OptionalSubscriber(modid = GadgetsNGizmosLibrary.MOD_ID)
public final class ServerResources{
    private static final Map<MinecraftServer,Set<AutoCloseable>> RESOURCES=new IdentityHashMap<>();
    private ServerResources(){}

    // Retain each resource once until it closes or its server stops
    public static synchronized void register(MinecraftServer server,AutoCloseable resource){
        Objects.requireNonNull(server);Objects.requireNonNull(resource);
        if(!RESOURCES.computeIfAbsent(server,key -> Collections.newSetFromMap(new IdentityHashMap<>())).add(resource))
            throw new IllegalArgumentException("Server resource is already registered");
    }

    public static synchronized void unregister(MinecraftServer server,AutoCloseable resource){
        Set<AutoCloseable> resources=RESOURCES.get(server);
        if(resources==null) return;
        resources.remove(resource);
        if(resources.isEmpty()) RESOURCES.remove(server);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void stopping(ServerStoppingEvent evt){
        Set<AutoCloseable> resources;
        synchronized(ServerResources.class){ resources=RESOURCES.remove(evt.getServer()); }
        if(resources==null) return;
        for(AutoCloseable resource:resources){
            try{resource.close();}
            catch(Exception err){LogUtils.getLogger().error("Failed to close a server resource",err);}
        }
    }
}
