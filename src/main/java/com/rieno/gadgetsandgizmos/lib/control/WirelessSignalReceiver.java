package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.function.Supplier;

// Own a passive receiver through the installed wireless provider
public final class WirelessSignalReceiver implements AutoCloseable{
    private final FrequencyBinding binding = new FrequencyBinding("receiver");
    private final WirelessSignalLink link;
    private int strength;
    private boolean closed;

    public WirelessSignalReceiver(Supplier<BlockPos> position){
        link = WirelessSignals.create(true, () -> !closed, position, value -> strength = value);
    }

    public void bind(Level level, ItemStack first, ItemStack second){
        if(closed) throw new IllegalStateException("Receiver is closed");
        binding.set(first, second);
        if(level == null || !binding.isBound()){
            link.unregister(); strength = 0; return;
        }
        link.refresh(level, binding);
        strength = link.signal(level);
    }

    public int strength(){ return strength; }

    @Override public void close(){
        if(closed) return;
        link.unregister(); strength = 0; closed = true;
    }
}
