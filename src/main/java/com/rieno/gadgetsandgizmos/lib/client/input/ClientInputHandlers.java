package com.rieno.gadgetsandgizmos.lib.client.input;

import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

// Route captured gameplay input without depending on a consuming mod
public final class ClientInputHandlers{
    private static final Map<ResourceLocation, Handler> HANDLERS = new LinkedHashMap<>();
    private static volatile List<Handler> handlers = List.of();

    private ClientInputHandlers(){}

    public static synchronized void register(ResourceLocation id, Handler handler){
        Objects.requireNonNull(id); Objects.requireNonNull(handler);
        if(HANDLERS.putIfAbsent(id, handler) != null) throw new IllegalStateException("Input handler already registered: " + id);
        handlers = List.copyOf(HANDLERS.values());
    }

    public static boolean key(int key, int scanCode, int action){
        for(var handler : handlers) if(handler.key(key, scanCode, action)) return true;
        return false;
    }
    public static boolean move(double yaw, double pitch){
        for(var handler : handlers) if(handler.move(yaw, pitch)) return true;
        return false;
    }
    public static boolean button(int button, int action){
        for(var handler : handlers) if(handler.button(button, action)) return true;
        return false;
    }
    public static boolean scroll(double horizontal, double vertical){
        for(var handler : handlers) if(handler.scroll(horizontal, vertical)) return true;
        return false;
    }

    public interface Handler{
        default boolean key(int key, int scanCode, int action){ return false; }
        default boolean move(double yaw, double pitch){ return false; }
        default boolean button(int button, int action){ return false; }
        default boolean scroll(double horizontal, double vertical){ return false; }
    }
}
