package com.rieno.gadgetsandgizmos.lib.physics;

import com.rieno.gadgetsandgizmos.lib.GadgetsNGizmosLibrary;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.tracking_points.SubLevelTrackingPointSavedData;
import dev.ryanhcode.sable.sublevel.tracking_points.TrackingPoint;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.UUID;

// Preserve Sable tracking persistence without loading its types in vanilla consumers
public final class SableBlockTracking implements BlockTracking.Provider{
    private SableBlockTracking(){}

    public static void register(){
        BlockTracking.register(ResourceLocation.fromNamespaceAndPath(GadgetsNGizmosLibrary.MOD_ID, "sable"), new SableBlockTracking());
    }
    @Override public @Nullable BlockTracking.Point read(ServerLevel level, UUID id){
        var point = SubLevelTrackingPointSavedData.getOrLoad(level).getTrackingPoint(id);
        if(point == null) return null;
        var pos = point.point();
        var fallback = point.globalPlaceholderPosition();
        return new BlockTracking.Point(point.inSubLevel() ? point.subLevelID() : null,
                new Vec3(pos.x(), pos.y(), pos.z()), fallback == null ? null : new Vec3(fallback.x(), fallback.y(), fallback.z()));
    }
    @Override public void write(ServerLevel level, UUID id, BlockTracking.Point point){
        var body = point.scope() == null ? null : SableLevelApi.subLevel(level, point.scope());
        var pointer = body instanceof ServerSubLevel server ? server.getLastSerializationPointer() : null;
        var pos = point.point(); var fallback = point.fallback();
        SubLevelTrackingPointSavedData.getOrLoad(level).setTrackingPoint(id,
                new TrackingPoint(point.inSubLevel(), point.scope(), pointer, new Vector3d(pos.x, pos.y, pos.z),
                        fallback == null ? null : new Vector3d(fallback.x, fallback.y, fallback.z)));
    }
    @Override public void remove(ServerLevel level, UUID id){
        SubLevelTrackingPointSavedData.getOrLoad(level).removeTrackingPoint(id);
    }
}
