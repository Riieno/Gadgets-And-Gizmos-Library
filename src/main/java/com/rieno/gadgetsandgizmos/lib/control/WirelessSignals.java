package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

// Install wireless capabilities when their owning mod is present and retain inert links otherwise
public final class WirelessSignals{
    private static final WirelessSignalLink UNAVAILABLE = new WirelessSignalLink(){
        @Override public void refresh(Level level, FrequencyBinding binding){}
        @Override public void unregister(){}
        @Override public boolean registered(){ return false; }
        @Override public int signal(Level level){ return 0; }
        @Override public void transmit(int strength){}
        @Override public void update(){}
    };
    private static volatile Factory factory = (input, alive, position, receive) -> UNAVAILABLE;
    private static volatile ResourceLocation owner;

    private WirelessSignals(){}
    public static boolean isAvailable(){ return owner != null; }

    public static synchronized void register(ResourceLocation id, Factory provider){
        Objects.requireNonNull(id, "id"); Objects.requireNonNull(provider, "factory");
        if(owner != null) throw new IllegalStateException("Wireless signals are already supplied by " + owner);
        owner = id; factory = provider;
    }
    public static WirelessSignalLink create(boolean input, BooleanSupplier alive, Supplier<BlockPos> position, IntConsumer receive){
        return factory.create(input, Objects.requireNonNull(alive), Objects.requireNonNull(position), Objects.requireNonNull(receive));
    }
    @FunctionalInterface public interface Factory{
        WirelessSignalLink create(boolean input, BooleanSupplier alive, Supplier<BlockPos> position, IntConsumer receive);
    }
}
