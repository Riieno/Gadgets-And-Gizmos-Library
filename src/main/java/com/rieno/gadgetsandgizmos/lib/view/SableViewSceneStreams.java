package com.rieno.gadgetsandgizmos.lib.view;

import com.rieno.gadgetsandgizmos.lib.physics.SableAssemblyHullApi;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.util.SableBufferUtils;
import io.netty.buffer.Unpooled;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import java.util.LinkedHashMap;

// Reuse Sable's loaded plot chunks and authoritative transforms without adding player tracking tickets.
public final class SableViewSceneStreams{
    private SableViewSceneStreams(){}
    public static void register(){
        ViewSceneStreams.terrain((level, pose, metadata) -> {
            var chunks = new LinkedHashMap<Long, LevelChunk>();
            var bodies = new ListTag();
            var container = SubLevelContainer.getContainer(level);
            if(container == null) return chunks;
            int distance = ViewSceneStreams.clampRenderDistance(metadata.getInt("RenderDistance")) * 32;
            var visible = AABB.ofSize(pose.position(), distance, distance, distance);
            for(var body : container.getAllSubLevels()){
                var bounds = SableAssemblyHullApi.worldBounds(body);
                if(body.isRemoved() || bounds == null || !bounds.intersects(visible) || bodies.size() >= 16) continue;
                var plot = body.getPlot();
                var entry = new CompoundTag();
                entry.putUUID("Id", body.getUniqueId());
                entry.putInt("PlotX", (plot.getChunkMin().x >> container.getLogPlotSize()) - container.getOrigin().x);
                entry.putInt("PlotZ", (plot.getChunkMin().z >> container.getLogPlotSize()) - container.getOrigin().y);
                var box = plot.getBoundingBox();
                entry.putIntArray("Bounds",new int[]{box.minX(),box.minY(),box.minZ(),box.maxX(),box.maxY(),box.maxZ()});
                var buffer = new FriendlyByteBuf(Unpooled.buffer());
                try{
                    SableBufferUtils.write(buffer,body.logicalPose());
                    byte[] bytes = new byte[buffer.readableBytes()]; buffer.readBytes(bytes);
                    entry.putByteArray("Pose",bytes);
                }finally{buffer.release();}
                bodies.add(entry);
                for(var holder : plot.getLoadedChunks()){
                    var chunk = holder.getChunk();
                    if(chunk != null && chunks.size() < 32) chunks.put(chunk.getPos().toLong(),chunk);
                }
            }
            metadata.put("Bodies",bodies);
            return chunks;
        });
    }
}
