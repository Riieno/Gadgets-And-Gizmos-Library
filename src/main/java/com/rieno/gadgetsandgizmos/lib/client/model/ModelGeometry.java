package com.rieno.gadgetsandgizmos.lib.client.model;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import com.rieno.gadgetsandgizmos.lib.GadgetsNGizmosLibrary;
import com.rieno.gadgetsandgizmos.lib.compat.OptionalSubscriber;
import com.rieno.gadgetsandgizmos.lib.geometry.ModelElementGeometry;
import com.rieno.gadgetsandgizmos.lib.geometry.PlanarSurface;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

// Cache resource-pack model geometry for displays and client selection outlines.
@OptionalSubscriber(modid = GadgetsNGizmosLibrary.MOD_ID, value = Dist.CLIENT)
public final class ModelGeometry{
    private static final Map<ResourceLocation, Optional<JsonObject>> MODELS = new HashMap<>();
    private static final Map<Face, Optional<PlanarSurface>> SURFACES = new HashMap<>();
    private static final Map<ResourceLocation, Optional<VoxelShape>> SHAPES = new HashMap<>();
    private ModelGeometry(){}

    public static @Nullable PlanarSurface surface(ResourceLocation model, String element, Direction face, double offset){
        return SURFACES.computeIfAbsent(new Face(model, element, face, offset), key -> {
            JsonObject json = load(model);
            return Optional.ofNullable(json == null ? null : ModelElementGeometry.surface(json, element, face, offset));
        }).orElse(null);
    }

    public static @Nullable VoxelShape shape(ResourceLocation model){
        return SHAPES.computeIfAbsent(model, key -> {
            JsonObject json = load(key);
            return Optional.ofNullable(json == null ? null : ModelElementGeometry.shape(json));
        }).orElse(null);
    }

    @SubscribeEvent public static void registerReloadListeners(RegisterClientReloadListenersEvent event){
        event.registerReloadListener((ResourceManagerReloadListener) resources -> {
            MODELS.clear(); SURFACES.clear(); SHAPES.clear();
        });
    }

    private static @Nullable JsonObject load(ResourceLocation model){
        if(MODELS.containsKey(model)) return MODELS.get(model).orElse(null);
        Set<ResourceLocation> visited = new HashSet<>();
        ResourceLocation current = model;
        while(visited.add(current)){
            var resource = Minecraft.getInstance().getResourceManager().getResource(
                    current.withPath("models/" + current.getPath() + ".json"));
            if(resource.isEmpty()) break;
            try(var reader = resource.get().openAsReader()){
                JsonObject json = GsonHelper.parse(reader);
                if(json.has("geometry")) json = json.getAsJsonObject("geometry");
                if(json.has("elements")){
                    MODELS.put(model, Optional.of(json));
                    return json;
                }
                if(!json.has("parent")) break;
                current = ResourceLocation.parse(json.get("parent").getAsString());
            }catch(IOException | RuntimeException err){
                LogUtils.getLogger().warn("Could not read display geometry from {}", current, err);
                break;
            }
        }
        MODELS.put(model, Optional.empty());
        return null;
    }

    private record Face(ResourceLocation model, String element, Direction face, double offset){}
}
