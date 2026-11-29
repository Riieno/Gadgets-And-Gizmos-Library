package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.world.level.Level;

// Retain wireless state without exposing a particular mod's frequency or endpoint classes
public interface WirelessSignalLink{
    void refresh(Level level, FrequencyBinding binding);
    void unregister();
    boolean registered();
    int signal(Level level);
    void transmit(int strength);
    void update();
}
