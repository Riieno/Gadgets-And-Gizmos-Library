package com.rieno.gadgetsandgizmos.lib.client.model;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonObject;
import net.minecraft.client.renderer.block.model.BlockElement;
import net.minecraft.client.renderer.block.model.BlockElementRotation;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.*;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.model.geometry.*;
import java.util.function.Function;

// Keep exported element angles while using Minecraft's ordinary face baking.
public final class ExtendedElementsModel implements IUnbakedGeometry<ExtendedElementsModel>{
    private final BlockModel model;
    private ExtendedElementsModel(BlockModel model){ this.model = model; }

    @Override public void resolveParents(Function<ResourceLocation, UnbakedModel> models, IGeometryBakingContext context){ model.resolveParents(models); }
    @Override public BakedModel bake(IGeometryBakingContext context, ModelBaker baker,
            Function<Material, TextureAtlasSprite> sprites, ModelState state, ItemOverrides overrides){
        if(!context.getRootTransform().isIdentity()) state = UnbakedGeometryHelper.composeRootTransformIntoModelState(state, context.getRootTransform());
        return model.bake(baker, model, sprites, state, true);
    }

    public static final class Loader implements IGeometryLoader<ExtendedElementsModel>{
        public static final Loader INSTANCE = new Loader();
        private Loader(){}
        @Override public ExtendedElementsModel read(JsonObject source, JsonDeserializationContext context){
            JsonObject json;
            if(source.has("source")){
                ResourceLocation id = ResourceLocation.parse(source.get("source").getAsString());
                try(var reader = net.minecraft.client.Minecraft.getInstance().getResourceManager()
                        .openAsReader(id.withPath("models/" + id.getPath() + ".json"))){
                    json = net.minecraft.util.GsonHelper.parse(reader);
                    if(json.has("geometry")) json = json.getAsJsonObject("geometry");
                }catch(java.io.IOException err){ throw new IllegalArgumentException("Cannot load model geometry " + id, err); }
            }else json = source.getAsJsonObject("geometry").deepCopy();
            json.remove("loader");
            var elements = json.getAsJsonArray("elements");
            float[] angles = new float[elements.size()];
            for(int idx = 0; idx < elements.size(); idx++){
                JsonObject element = elements.get(idx).getAsJsonObject();
                if(!element.has("rotation")) continue;
                JsonObject rotation = element.getAsJsonObject("rotation");
                angles[idx] = rotation.get("angle").getAsFloat();
                if(!Float.isFinite(angles[idx]) || Math.abs(angles[idx]) > 45F) throw new IllegalArgumentException("Element angle must be between -45 and 45 degrees");
                if(rotation.has("rescale") && rotation.get("rescale").getAsBoolean()
                        && angles[idx] != 0 && Math.abs(angles[idx]) != 22.5F && Math.abs(angles[idx]) != 45F)
                    throw new IllegalArgumentException("Rescaled elements require a standard Minecraft angle");
                rotation.addProperty("angle", 0);
            }
            BlockModel model = context.deserialize(json, BlockModel.class);
            for(int idx = 0; idx < angles.length; idx++){
                BlockElement element = model.getElements().get(idx);
                if(element.rotation == null) continue;
                var rotation = element.rotation;
                model.getElements().set(idx, new BlockElement(element.from, element.to, element.faces,
                        new BlockElementRotation(rotation.origin(), rotation.axis(), angles[idx], rotation.rescale()),
                        element.shade, element.getFaceData()));
            }
            return new ExtendedElementsModel(model);
        }
    }
}
