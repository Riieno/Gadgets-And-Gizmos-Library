package com.rieno.gadgetsandgizmos.lib.hologram;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Immutable root-world observations shared by projectors, scripts and navigation workers
public record WorldSurvey(long tick, HologramRegion region, Map<Long, ColumnChunk> chunks,
                          Map<UUID, Body> sublevels, Map<UUID, Living> entities){
    public WorldSurvey{
        chunks = com.rieno.gadgetsandgizmos.lib.util.LongKeySnapshot.copyOf(chunks);
        sublevels = Map.copyOf(sublevels);
        entities = Map.copyOf(entities);
    }

    public record Surface(int y, String block, Map<String, String> properties){
        public Surface{ properties = Map.copyOf(properties); }
    }
    public record ColumnChunk(int x, int z, long tick, List<Surface> columns){
        public ColumnChunk{
            columns = List.copyOf(columns);
            if(columns.size() != 256) throw new IllegalArgumentException("Expected 256 surface columns");
        }
    }
    public record Body(UUID id, String name, Vec3 position, Vec3 velocity, List<Double> orientation, AABB bounds){
        public Body{ orientation = List.copyOf(orientation); }
    }
    public record Living(UUID id, String name, String type, Vec3 position, Vec3 velocity, double health){}

    // Missing and expired observations remain unknown rather than becoming empty space
    public Surface surface(int x, int z){
        ColumnChunk chunk = chunks.get(net.minecraft.world.level.ChunkPos.asLong(x >> 4, z >> 4));
        return chunk == null || tick - chunk.tick() > 40 ? null : chunk.columns().get((x & 15) * 16 + (z & 15));
    }

    // Find the highest observed surface under the entire requested footprint
    public double terrainHeight(AABB bounds){
        if(bounds.minX < region.minX() * 16 || bounds.minZ < region.minZ() * 16
                || bounds.maxX >= (region.maxX() + 1) * 16 || bounds.maxZ >= (region.maxZ() + 1) * 16) return Double.NaN;
        double height = Double.NEGATIVE_INFINITY;
        int minX = (int)Math.floor(bounds.minX), maxX = (int)Math.floor(bounds.maxX);
        int minZ = (int)Math.floor(bounds.minZ), maxZ = (int)Math.floor(bounds.maxZ);
        for(int chunkX = minX >> 4; chunkX <= maxX >> 4; chunkX++){
            for(int chunkZ = minZ >> 4; chunkZ <= maxZ >> 4; chunkZ++){
                ColumnChunk chunk = chunks.get(net.minecraft.world.level.ChunkPos.asLong(chunkX, chunkZ));
                if(chunk == null || tick - chunk.tick() > 40) return Double.NaN;
                int firstX = Math.max(minX, chunkX * 16), lastX = Math.min(maxX, chunkX * 16 + 15);
                int firstZ = Math.max(minZ, chunkZ * 16), lastZ = Math.min(maxZ, chunkZ * 16 + 15);
                for(int x = firstX; x <= lastX; x++) for(int z = firstZ; z <= lastZ; z++){
                    height = Math.max(height, chunk.columns().get((x & 15) * 16 + (z & 15)).y() + 1.0D);
                }
            }
        }
        return height;
    }

    public Map<String, Object> heightmap(){ return columns(false); }
    public Map<String, Object> blockmap(){ return columns(true); }

    private Map<String, Object> columns(boolean blocks){
        Map<String, Object> res = new LinkedHashMap<>();
        for(ColumnChunk chunk : chunks.values()){
            Map<String, Object> columns = new LinkedHashMap<>();
            for(int x = 0; x < 16; x++) for(int z = 0; z < 16; z++){
                Surface surface = chunk.columns().get(x * 16 + z);
                columns.put((chunk.x() * 16 + x) + "," + (chunk.z() * 16 + z), blocks
                        ? Map.of("y", surface.y(), "block", surface.block(), "properties", surface.properties()) : surface.y());
            }
            res.put(chunk.x() + "," + chunk.z(), Map.of("tick", chunk.tick(), "columns", columns));
        }
        return Map.copyOf(res);
    }

    public Map<String, Object> entityMap(){
        Map<String, Object> res = new LinkedHashMap<>();
        entities.forEach((id, entity) -> res.put(id.toString(), Map.of("id", id.toString(), "name", entity.name(),
                "type", entity.type(), "position", coordinates(entity.position()), "velocity", coordinates(entity.velocity()), "health", entity.health())));
        return Map.copyOf(res);
    }

    public Map<String, Object> sublevelMap(){
        Map<String, Object> res = new LinkedHashMap<>();
        sublevels.forEach((id, body) -> res.put(id.toString(), Map.of("id", id.toString(), "name", body.name(),
                "position", coordinates(body.position()), "velocity", coordinates(body.velocity()), "orientation", body.orientation(),
                "bounds", Map.of("min", coordinates(new Vec3(body.bounds().minX, body.bounds().minY, body.bounds().minZ)),
                        "max", coordinates(new Vec3(body.bounds().maxX, body.bounds().maxY, body.bounds().maxZ))))));
        return Map.copyOf(res);
    }

    public Map<String, Object> data(){
        return Map.of("tick", tick, "chunkWidth", region.width(), "minChunkX", region.minX(), "minChunkZ", region.minZ(),
                "complete", chunks.size() == region.width() * region.width(), "Heightmap", heightmap(), "Blockmap", blockmap(),
                "Entities", entityMap(), "Sublevels", sublevelMap());
    }

    // Export one chunk at a time for bounded websocket messages
    public Map<String, Object> chunkData(int x, int z){
        var chunk = chunks.get(net.minecraft.world.level.ChunkPos.asLong(x, z));
        if(chunk == null) return Map.of("loaded", false, "chunkX", x, "chunkZ", z, "tick", tick);
        var page = new WorldSurvey(tick, new HologramRegion(new net.minecraft.world.level.ChunkPos(x, z), 1),
                Map.of(net.minecraft.world.level.ChunkPos.asLong(x, z), chunk), Map.of(), Map.of());
        return Map.of("loaded", true, "chunkX", x, "chunkZ", z, "tick", chunk.tick(),
                "Heightmap", page.heightmap(), "Blockmap", page.blockmap());
    }

    public static Map<String, Double> coordinates(Vec3 pos){ return Map.of("x", pos.x, "y", pos.y, "z", pos.z); }
}
