package com.rieno.gadgetsandgizmos.lib.hologram;

import com.rieno.gadgetsandgizmos.lib.compat.OptionalSubscriber;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

@OptionalSubscriber(modid = "gadgetsngizmos")
final class WorldSurveyEvents{
    @SubscribeEvent public static void loaded(ChunkEvent.Load event){
        if(event.getLevel() instanceof ServerLevel level) WorldSurveyApi.invalidate(level, event.getChunk().getPos());
    }
    @SubscribeEvent public static void unloaded(ChunkEvent.Unload event){
        if(event.getLevel() instanceof ServerLevel level) WorldSurveyApi.invalidate(level, event.getChunk().getPos());
    }
    @SubscribeEvent public static void unloaded(LevelEvent.Unload event){
        if(event.getLevel() instanceof ServerLevel level) WorldSurveyApi.forget(level);
    }
}
