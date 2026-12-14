package com.rieno.gadgetsandgizmos.lib.client.render;

import com.rieno.gadgetsandgizmos.lib.navigation.WorldMapTile;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

// Retain occupied pixels at each zoom level so a change of scale never discards known terrain.
final class WorldMapCoverage{
    private static final int SIZE = WorldMapTile.SIZE;
    private static final int TILES_PER_SCALE = 96;
    private final Map<Integer, Map<WorldMapTile, Tile>> scales = new HashMap<>();

    Tile get(WorldMapTile tile){
        var scale = scales.get(tile.step());
        return scale == null ? null : scale.get(tile);
    }

    void clear(){ scales.clear(); }

    void retain(WorldMapTile source, int[] colors){
        if(colors.length != SIZE * SIZE) return;
        boolean occupied = false;
        for(int color : colors){
            if(color != 0){ occupied = true; break; }
        }
        if(!occupied) return;

        int minX = source.minX(), minZ = source.minZ();
        int quality = Integer.numberOfTrailingZeros(source.step()) + 1;
        int[] patch = colors;
        int side = SIZE;
        for(int step = source.step(); step <= WorldMapTile.MAX_STEP; step <<= 1){
            int span = step * SIZE;
            var address = new WorldMapTile(source.dimension(), step, Math.floorDiv(minX, span), Math.floorDiv(minZ, span));
            var scale = scales.computeIfAbsent(step, ignored -> new LinkedHashMap<>(16, .75F, true));
            var tile = scale.computeIfAbsent(address, ignored -> new Tile());
            int x = Math.floorDiv(minX - address.minX(), step), z = Math.floorDiv(minZ - address.minZ(), step);
            tile.merge(patch, side, x, z, quality);
            if(scale.size() > TILES_PER_SCALE) scale.remove(scale.keySet().iterator().next());
            if(side > 1){
                patch = reduce(patch, side);
                side /= 2;
            }
        }
    }

    // Ignore empty cells when shrinking terrain so isolated chunks still occupy a pixel.
    private static int[] reduce(int[] pixels, int side){
        int half = side / 2;
        var reduced = new int[half * half];
        for(int z = 0; z < half; z++) for(int x = 0; x < half; x++){
            int start = (z * side + x) * 2;
            int count = 0, red = 0, green = 0, blue = 0;
            for(int dz = 0; dz < 2; dz++) for(int dx = 0; dx < 2; dx++){
                int color = pixels[start + dz * side + dx];
                if(color == 0) continue;
                count++;
                red += color & 255;
                green += color >>> 8 & 255;
                blue += color >>> 16 & 255;
            }
            if(count != 0) reduced[z * half + x] = 0xFF000000 | blue / count << 16 | green / count << 8 | red / count;
        }
        return reduced;
    }

    static final class Tile{
        final int[] pixels = new int[SIZE * SIZE];
        private final byte[] quality = new byte[SIZE * SIZE];
        int revision;

        private void merge(int[] patch, int side, int x, int z, int sourceQuality){
            boolean changed = false;
            for(int dz = 0; dz < side; dz++) for(int dx = 0; dx < side; dx++){
                int color = patch[dz * side + dx];
                int index = (z + dz) * SIZE + x + dx;
                if(color == 0 || quality[index] != 0 && quality[index] < sourceQuality) continue;
                quality[index] = (byte)sourceQuality;
                if(pixels[index] != color){
                    pixels[index] = color;
                    changed = true;
                }
            }
            if(changed) revision++;
        }
    }
}
