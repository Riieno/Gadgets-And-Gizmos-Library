package com.rieno.gadgetsandgizmos.lib.physics;

import com.rieno.gadgetsandgizmos.lib.discovery.SubLevelBlockEntityCollector;
import com.rieno.gadgetsandgizmos.lib.geometry.ConvexHull3d;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

// Query the occupied convex hull in plot space while the body moves and rotates
public final class SableSubLevelHullApi{
    private static final int MAX_BLOCKS = 131072;
    private static final ThreadLocal<Map<SubLevel, CachedHull>> CACHE = ThreadLocal.withInitial(WeakHashMap::new);

    private SableSubLevelHullApi(){}

    // Missing or partially loaded bodies do not supply an interior gravity volume
    public static boolean contains(SubLevel body, Vec3 worldPoint){
        if(body == null || body.isRemoved() || body.getPlot() == null) return false;
        Vec3 point = body.logicalPose().transformPositionInverse(worldPoint);
        var bounds = body.getPlot().getBoundingBox();
        if(bounds == null || point.x < bounds.minX() || point.x > bounds.maxX() + 1
                || point.y < bounds.minY() || point.y > bounds.maxY() + 1
                || point.z < bounds.minZ() || point.z > bounds.maxZ() + 1) return false;
        List<Section> sections = sections(body);
        if(sections == null) return false;
        CachedHull prev = CACHE.get().get(body);
        if(prev == null || !prev.sections.equals(sections)){
            prev = new CachedHull(sections, build(body));
            CACHE.get().put(body, prev);
        }
        return prev.hull != null && prev.hull.contains(point.x, point.y, point.z);
    }

    private static @Nullable List<Section> sections(SubLevel body){
        List<Section> res = new ArrayList<>();
        for(var holder : body.getPlot().getLoadedChunks()){
            var chunk = holder.getChunk();
            if(chunk == null) return null;
            for(LevelChunkSection section : chunk.getSections()){
                if(!(section instanceof CollisionBlockIndex.Revision revision)) return null;
                res.add(new Section(section, revision.collisionBlockRevision()));
            }
        }
        return res.isEmpty() ? null : res;
    }

    // Only the upper and lower vertices of each column can contribute to the convex surface
    private static @Nullable ConvexHull3d build(SubLevel body){
        var blocks = SubLevelBlockEntityCollector.getLoadedBlocks(body, MAX_BLOCKS + 1);
        if(blocks.size() > MAX_BLOCKS) return null;
        Map<Long, int[]> columns = new LinkedHashMap<>();
        for(var block : blocks){
            BlockPos pos = block.position();
            for(int x = 0; x <= 1; x++) for(int z = 0; z <= 1; z++){
                long key = BlockPos.asLong(pos.getX() + x, 0, pos.getZ() + z);
                int[] heights = columns.computeIfAbsent(key, ignored -> new int[]{pos.getY(), pos.getY() + 1});
                heights[0] = Math.min(heights[0], pos.getY());
                heights[1] = Math.max(heights[1], pos.getY() + 1);
            }
        }
        List<ConvexHull3d.Point> points = new ArrayList<>();
        columns.forEach((key, heights) -> {
            BlockPos pos = BlockPos.of(key);
            points.add(new ConvexHull3d.Point(pos.getX(), heights[0], pos.getZ()));
            points.add(new ConvexHull3d.Point(pos.getX(), heights[1], pos.getZ()));
        });
        return ConvexHull3d.of(points);
    }

    private record Section(LevelChunkSection section, long revision){}
    private record CachedHull(List<Section> sections, @Nullable ConvexHull3d hull){}
}
