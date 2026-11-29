package com.rieno.gadgetsandgizmos.lib.compat.propulsion;

import org.jetbrains.annotations.Nullable;

// The latest hit from a lidar's own settings-driven raycast, kept without casting a second ray
public interface LidarHitCache{
    // The native hit, or null when the last sweep found nothing
    @Nullable Object gadgetsngizmos$lidarHit();

    // Game time of the last sweep, or Long.MIN_VALUE before the first
    long gadgetsngizmos$lidarHitTick();
}
