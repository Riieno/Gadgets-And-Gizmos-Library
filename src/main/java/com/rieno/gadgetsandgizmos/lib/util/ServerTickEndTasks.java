package com.rieno.gadgetsandgizmos.lib.util;

import com.rieno.gadgetsandgizmos.lib.compat.OptionalSubscriber;
import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import java.util.*;

/** Coalesce owning-thread observations after entity and block-entity producers finish the current tick. */
@OptionalSubscriber(modid = "gadgetsngizmos")
public final class ServerTickEndTasks{
    private static final Map<MinecraftServer, Map<Object, Runnable>> SERVERS = new IdentityHashMap<>();
    private ServerTickEndTasks(){}
    public static boolean schedule(MinecraftServer server, Object owner, Runnable task){
        if(!server.isSameThread()) throw new IllegalStateException("End-of-tick tasks belong to the server thread");
        var tasks = SERVERS.computeIfAbsent(server, ignored -> new LinkedHashMap<>());
        if(tasks.size() >= 4096 && !tasks.containsKey(owner)) return false;
        tasks.put(Objects.requireNonNull(owner), Objects.requireNonNull(task)); return true;
    }
    public static void cancel(MinecraftServer server, Object owner){
        var tasks = SERVERS.get(server); if(tasks == null) return;
        tasks.remove(owner); if(tasks.isEmpty()) SERVERS.remove(server);
    }
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void tick(ServerTickEvent.Post event){
        var tasks = SERVERS.remove(event.getServer()); if(tasks == null) return;
        for(var task : tasks.values()) task.run();
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event){ SERVERS.remove(event.getServer()); }
}
