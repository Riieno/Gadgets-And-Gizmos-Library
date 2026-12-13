package com.rieno.gadgetsandgizmos.lib.client.view;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.util.SableBufferUtils;
import io.netty.buffer.Unpooled;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import java.util.HashSet;
import java.util.UUID;

// Populate the isolated feed world's native Sable container before its plot chunks arrive.
public final class SableStreamedViewClient{
    private SableStreamedViewClient(){}
    public static void register(){
        StreamedViewClient.terrainDisposer(level -> {
            var container = SubLevelContainer.getContainer(level);
            if(container != null) for(var body : java.util.List.copyOf(container.getAllSubLevels()))
                container.removeSubLevel(body,SubLevelRemovalReason.UNLOADED);
        });
        StreamedViewClient.terrain((level,data) -> {
            var container = SubLevelContainer.getContainer(level);
            if(container == null) return;
            var retained = new HashSet<UUID>();
            var bodies = data.getList("Bodies",Tag.TAG_COMPOUND);
            for(int index=0;index<bodies.size();index++){
                var body = bodies.getCompound(index);
                var id = body.getUUID("Id"); retained.add(id);
                var buffer = new FriendlyByteBuf(Unpooled.wrappedBuffer(body.getByteArray("Pose")));
                Pose3d pose;
                try{pose=SableBufferUtils.read(buffer,new Pose3d());}finally{buffer.release();}
                var current = (ClientSubLevel)container.getSubLevel(id);
                boolean created = current == null;
                if(created) current = (ClientSubLevel)container.allocateSubLevel(id,body.getInt("PlotX"),body.getInt("PlotZ"),pose);
                current.logicalPose().set(pose);
                current.getInterpolator().setFirstPoses(pose,pose);
                var bounds = body.getIntArray("Bounds");
                if(bounds.length==6)current.getPlot().setBoundingBox(new BoundingBox3i(bounds[0],bounds[1],bounds[2],bounds[3],bounds[4],bounds[5]));
                current.forceUpdateBounds();
                if(created) current.updateRenderData();
            }
            for(var body : java.util.List.copyOf(container.getAllSubLevels()))
                if(!retained.contains(body.getUniqueId()))container.removeSubLevel(body,SubLevelRemovalReason.UNLOADED);
        });
    }
}
