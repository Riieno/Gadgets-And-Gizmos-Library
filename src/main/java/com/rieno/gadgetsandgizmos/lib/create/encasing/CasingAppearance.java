package com.rieno.gadgetsandgizmos.lib.create.encasing;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.Nullable;

// Retain a selected casing look on a block that keeps its own block entity
public interface CasingAppearance{
    // Model data key carrying the selected casing block id to the client model
    ModelProperty<ResourceLocation> MODEL_PROPERTY = new ModelProperty<>();

    @Nullable ResourceLocation getCasingAppearance();

    // Clear the look with null when restoring the default casing
    void setCasingAppearance(@Nullable ResourceLocation id);
}
