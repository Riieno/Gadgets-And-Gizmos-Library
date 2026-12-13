package com.rieno.gadgetsandgizmos.lib.navigation;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

// Keep each body's original corners so a planned turn never rotates an enclosing world AABB
public final class RigidHull{
    private final List<List<Vec3>> parts;
    private final List<Projection> projections = new ArrayList<>();

    public RigidHull(List<? extends List<Vec3>> parts){
        this.parts = parts.stream().map(List::copyOf).toList();
    }

    // Translation is deliberately outside the cache; unchanged local geometry and attitude share a footprint
    public synchronized List<AABB> relativeBoundsAt(Vec3 anchor, Quaterniondc orientation, double margin){
        double padding = Double.isFinite(margin) ? Math.max(0, margin) : 0;
        Quaterniond rotation = new Quaterniond(orientation).normalize();
        for(int idx = 0; idx < projections.size(); idx++){
            Projection previous = projections.get(idx);
            if(previous.anchor().distanceToSqr(anchor) <= 1.0E-12D && previous.margin() == padding
                    && Math.abs(previous.orientation().dot(rotation)) >= 1.0D - 1.0E-14D){
                if(idx > 0){ projections.remove(idx); projections.addFirst(previous); }
                return previous.bounds();
            }
        }
        List<AABB> bounds = new ArrayList<>();
        for(List<Vec3> part : parts){
            double minX = Double.POSITIVE_INFINITY, minY = minX, minZ = minX;
            double maxX = Double.NEGATIVE_INFINITY, maxY = maxX, maxZ = maxX;
            for(Vec3 corner : part){
                Vector3d point = rotation.transform(new Vector3d(corner.x - anchor.x, corner.y - anchor.y, corner.z - anchor.z));
                minX = Math.min(minX, point.x); minY = Math.min(minY, point.y); minZ = Math.min(minZ, point.z);
                maxX = Math.max(maxX, point.x); maxY = Math.max(maxY, point.y); maxZ = Math.max(maxZ, point.z);
            }
            if(!part.isEmpty()) bounds.add(new AABB(minX - padding, minY - padding, minZ - padding,
                    maxX + padding, maxY + padding, maxZ + padding));
        }
        List<AABB> result = List.copyOf(bounds);
        if(projections.size() >= 16) projections.removeLast();
        projections.addFirst(new Projection(anchor, rotation, padding, result));
        return result;
    }

    private record Projection(Vec3 anchor, Quaterniond orientation, double margin, List<AABB> bounds){}
}
