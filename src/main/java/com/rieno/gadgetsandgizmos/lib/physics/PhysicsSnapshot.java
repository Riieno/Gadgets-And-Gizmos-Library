package com.rieno.gadgetsandgizmos.lib.physics;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import java.util.List;
import java.util.UUID;
import java.util.Objects;
import java.util.function.BiFunction;

// Query bounded mass and force data without loading the optional physics engine
public record PhysicsSnapshot(UUID subLevelId, double mass, Bounds bounds, List<ForceVector> forces){
    private static BiFunction<Level, UUID, PhysicsSnapshot> provider = (level, id) -> empty(id);
    private static boolean registered;
    public PhysicsSnapshot{ forces = List.copyOf(forces); }
    public static boolean isAvailable(){ return registered; }
    public static PhysicsSnapshot collect(Level level, UUID id){ return provider.apply(level, id); }
    public static PhysicsSnapshot empty(UUID id){ return new PhysicsSnapshot(id, 0, Bounds.empty(), List.of()); }
    public static void register(BiFunction<Level, UUID, PhysicsSnapshot> val){
        if(registered) throw new IllegalStateException("Physics snapshot provider already registered");
        provider = Objects.requireNonNull(val);
        registered = true;
    }
    // Store the bounds
    public record Bounds(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        // Create empty bounds
        public static Bounds empty() {
            return new Bounds(0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D);
        }

        // Check if the bounds are empty
        public boolean emptyBounds() {
            return minX == maxX && minY == maxY && minZ == maxZ;
        }
    }

    // Store the force vector
    public record ForceVector(ResourceLocation groupId, int color,
                              double pointX, double pointY, double pointZ,
                              double forceX, double forceY, double forceZ)  {
        // Get the magnitude
        public double magnitude() {
            return Math.sqrt(forceX * forceX + forceY * forceY + forceZ * forceZ);
        }
    }
}
