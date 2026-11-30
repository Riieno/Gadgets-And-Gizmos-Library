package com.rieno.gadgetsandgizmos.lib.blockentity;

import net.minecraft.world.level.Level;

import java.util.concurrent.Executor;

// Keep block-entity lifecycle callbacks on the owning client or server game thread
public final class BlockEntityThreadTasks{
    private BlockEntityThreadTasks(){}

    public static void execute(Level level, Runnable task){
        if(level.isClientSide){
            Client.execute(task);
        }else{
            var server = level.getServer();
            if(server != null) dispatch(server.isSameThread(), server, task);
        }
    }

    static void dispatch(boolean owningThread, Executor executor, Runnable task){
        if(owningThread) task.run();
        else executor.execute(task);
    }

    private static final class Client{
        private static void execute(Runnable task){
            var client = net.minecraft.client.Minecraft.getInstance();
            dispatch(client.isSameThread(), client, task);
        }
    }
}
