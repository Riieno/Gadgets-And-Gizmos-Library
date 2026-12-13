package com.rieno.gadgetsandgizmos.lib.control;

// Mark removable compute media which enables powered access to other dimensions
public interface DimensionalLinkUpgrade{
    default boolean enabled(){ return true; }
}
