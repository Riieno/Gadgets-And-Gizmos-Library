package com.rieno.gadgetsandgizmos.lib.navigation;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

// Address north-up map terrain at several scales without tying it to a screen or transport.
public record WorldMapTile(ResourceLocation dimension, int step, int x, int z){
    public static final int SIZE = 32;
    public static final int MAX_STEP = 1 << 20;
    public static final int WORLD_LIMIT = 30_000_000;

    public WorldMapTile{
        if(dimension == null || step < 1 || step > MAX_STEP || Integer.bitCount(step) != 1
                || !validOrigin(x, step) || !validOrigin(z, step)) throw new IllegalArgumentException("Invalid map tile");
    }

    private static boolean validOrigin(int coordinate, int step){
        long span = (long) SIZE * step;
        return Math.abs(coordinate * span) <= WORLD_LIMIT + span;
    }

    public int span(){ return step * SIZE; }
    public int minX(){ return x * span(); }
    public int minZ(){ return z * span(); }

    public boolean intersects(double anchorX, double anchorZ, int radius){
        return minX() + span() > anchorX - radius && minX() < anchorX + radius
                && minZ() + span() > anchorZ - radius && minZ() < anchorZ + radius;
    }

    public CompoundTag toTag(){
        var tag = new CompoundTag();
        tag.putString("Dimension", dimension.toString());
        tag.putInt("Step", step);
        tag.putInt("X", x);
        tag.putInt("Z", z);
        return tag;
    }

    public static @Nullable WorldMapTile fromTag(CompoundTag tag){
        try{
            return new WorldMapTile(ResourceLocation.tryParse(tag.getString("Dimension")), tag.getInt("Step"),
                    tag.getInt("X"), tag.getInt("Z"));
        }catch(IllegalArgumentException invalid){
            return null;
        }
    }
}
