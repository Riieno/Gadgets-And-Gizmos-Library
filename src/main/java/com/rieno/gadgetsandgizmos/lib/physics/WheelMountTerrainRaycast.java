package com.rieno.gadgetsandgizmos.lib.physics;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.rieno.gadgetsandgizmos.lib.physics.SableAssemblyTopologyCache;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;

import java.util.Set;
import java.util.UUID;

// Retain the native wheel suspension terrain query
public interface WheelMountTerrainRaycast {
    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           Functions
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Get the cache used by this wheel mount
    SableAssemblyTopologyCache ct$getWheelMountTerrainTopology();

    // Configure a wheel suspension terrain cast
    default void ct$configureWheelMountTerrainCast(
            ClipContextExtension context, SubLevel wheelSubLevel
    ) {
        context.sable$setIgnoredSubLevel(wheelSubLevel);
    }
}
