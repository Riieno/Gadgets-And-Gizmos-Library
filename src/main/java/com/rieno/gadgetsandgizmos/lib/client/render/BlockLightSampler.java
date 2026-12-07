package com.rieno.gadgetsandgizmos.lib.client.render;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.phys.Vec3;
import java.util.function.ToIntFunction;

// Reuse repeated light lookups within one mesh presentation, never across frames or levels.
public final class BlockLightSampler implements ToIntFunction<Vec3>, AutoCloseable{
    private final Long2IntOpenHashMap values = new Long2IntOpenHashMap();
    private final BlockPos.MutableBlockPos cell = new BlockPos.MutableBlockPos();
    private BlockAndTintGetter level;
    private BlockPos origin;

    public BlockLightSampler reset(BlockAndTintGetter level, BlockPos origin){
        this.level = level; this.origin = origin;
        values.clear();
        return this;
    }

    @Override public int applyAsInt(Vec3 point){
        cell.set(point.x + origin.getX(), point.y + origin.getY(), point.z + origin.getZ());
        long key = cell.asLong();
        if(values.containsKey(key)) return values.get(key);
        int light = LevelRenderer.getLightColor(level, cell);
        values.put(key, light);
        return light;
    }

    @Override public void close(){ level = null; origin = null; values.clear(); }
}
