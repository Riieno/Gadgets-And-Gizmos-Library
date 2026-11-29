package com.rieno.gadgetsandgizmos.lib.physics;

import java.util.UUID;
import net.minecraft.core.BlockPos;

// Retain stable coupling references while an optional coupler implementation is unavailable
// Store the endpoint key
    public record CouplingEndpoint(UUID subLevelId, BlockPos position) implements Comparable<CouplingEndpoint> {
        // Initialize the endpoint key
        public CouplingEndpoint {
            position = position.immutable();
        }

        // Compare coupler endpoint keys
        @Override
        public int compareTo(CouplingEndpoint other) {
            int bySubLevel = subLevelId.toString().compareTo(other.subLevelId.toString());
            if (bySubLevel != 0) {
                return bySubLevel;
            }
            int byX = Integer.compare(position.getX(), other.position.getX());
            if (byX != 0) {
                return byX;
            }
            int byY = Integer.compare(position.getY(), other.position.getY());
            return byY != 0 ? byY : Integer.compare(position.getZ(), other.position.getZ());
        }
    }
