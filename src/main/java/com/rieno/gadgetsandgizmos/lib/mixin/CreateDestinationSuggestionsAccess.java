package com.rieno.gadgetsandgizmos.lib.mixin;

import com.simibubi.create.content.trains.schedule.DestinationSuggestions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

// Refresh asynchronously supplied names even when the player has not typed another character
@Mixin(value = DestinationSuggestions.class, remap = false)
public interface CreateDestinationSuggestionsAccess{
    @Accessor("previous")
    void gadgetsngizmos$previous(String value);
}
