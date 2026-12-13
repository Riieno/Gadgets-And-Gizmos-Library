package com.rieno.gadgetsandgizmos.lib.physics;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// Mask native voxel colliders while retaining the body's mass, pose and constraints
public final class SubLevelCollisionOverrides{
    private record Body(Level level, UUID id){}
    private static final Set<Body> DISABLED = ConcurrentHashMap.newKeySet();
    private SubLevelCollisionOverrides(){}
    public static boolean disabled(Level level, int blockX, int blockZ){
        if(DISABLED.isEmpty()) return false;
        var container = SubLevelContainer.getContainer(level); if(container == null) return false;
        var plot = container.getPlot(blockX >> 4, blockZ >> 4);
        return plot != null && DISABLED.contains(new Body(level, plot.getSubLevel().getUniqueId()));
    }
    public static void set(Level level, UUID id, boolean disabled){
        Body key = new Body(level, id);
        if(!(disabled ? DISABLED.add(key) : DISABLED.remove(key))) return;
        if(!(level instanceof ServerLevel server)) return;
        var container = SubLevelContainer.getContainer(server);
        if(container == null || !(container.getSubLevel(id) instanceof ServerSubLevel body) || body.isRemoved()) return;
        var pipeline = container.physicsSystem().getPipeline();
        for(var holder : body.getPlot().getLoadedChunks()){
            var chunk = holder.getChunk(); if(chunk == null) continue;
            var sections = chunk.getSections();
            for(int index = 0; index < sections.length; index++) if(!sections[index].hasOnlyAir()){
                pipeline.handleChunkSectionRemoval(chunk.getPos().x, chunk.getSectionYFromSectionIndex(index), chunk.getPos().z);
                pipeline.handleChunkSectionAddition(sections[index], chunk.getPos().x, chunk.getSectionYFromSectionIndex(index), chunk.getPos().z, true);
            }
        }
        pipeline.wakeUp(body);
    }
    public static void clear(MinecraftServer server){ DISABLED.removeIf(body -> body.level.getServer() == server); }
    public static void clear(Level level){ DISABLED.removeIf(body -> body.level == level); }
}
