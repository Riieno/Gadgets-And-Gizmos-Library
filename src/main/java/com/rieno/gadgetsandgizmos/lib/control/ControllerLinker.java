package com.rieno.gadgetsandgizmos.lib.control;

// Identify compatible linker items independently of the owning mod
public interface ControllerLinker{
    // Handheld readers can edit removable media without being installable media themselves.
    default boolean canInstallInController(){ return true; }
}
