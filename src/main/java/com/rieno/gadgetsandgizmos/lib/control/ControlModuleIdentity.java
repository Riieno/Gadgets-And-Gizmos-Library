package com.rieno.gadgetsandgizmos.lib.control;

import java.util.UUID;
import org.jetbrains.annotations.Nullable;

// Preserve the placer when either consumer embeds or restores a ship control module
public interface ControlModuleIdentity{
    @Nullable UUID placerId();
    void setPlacerId(@Nullable UUID id);
}
