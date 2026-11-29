package com.rieno.gadgetsandgizmos.lib.control;

import org.jetbrains.annotations.Nullable;
import java.util.UUID;

// Preserve control-module presence and ownership when another block contains it
public interface ControlModuleCarrier{
    boolean hasControlModule();
    @Nullable UUID controlModulePlacerId();
}
