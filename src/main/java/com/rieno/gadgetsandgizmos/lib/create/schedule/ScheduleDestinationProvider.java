package com.rieno.gadgetsandgizmos.lib.create.schedule;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.List;

// Supply named destinations for a custom item using Create's schedule editor
public interface ScheduleDestinationProvider{
    // Resolve destinations on the server without loading additional chunks
    List<Destination> scheduleDestinations(ServerPlayer player, ItemStack schedule);

    // Lower distances appear first in Create's existing autocomplete
    record Destination(String name, int distance){}
}
