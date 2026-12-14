package com.rieno.gadgetsandgizmos.lib.client.model;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.*;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.*;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.CompositeModel;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.geometry.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.*;

// Bake both visual variants once and select their cached geometry at draw time.
public final class ConfigurableModel implements IUnbakedGeometry<ConfigurableModel>{
    private static final Map<ResourceLocation, BooleanSupplier> CHOICES = new ConcurrentHashMap<>();
    private final ResourceLocation choice;
    private final BlockModel legacy, alternate;
    private final boolean variantTransforms;
    private ConfigurableModel(ResourceLocation choice, BlockModel legacy, BlockModel alternate, boolean variantTransforms){
        this.choice = choice; this.legacy = legacy; this.alternate = alternate;
        this.variantTransforms = variantTransforms;
    }
    public static void register(ResourceLocation id, BooleanSupplier alternate){
        if(CHOICES.putIfAbsent(id, alternate) != null) throw new IllegalArgumentException("Model choice already registered: " + id);
    }
    @Override public void resolveParents(Function<ResourceLocation, UnbakedModel> models, IGeometryBakingContext context){
        legacy.resolveParents(models); alternate.resolveParents(models);
    }
    @Override public BakedModel bake(IGeometryBakingContext context, ModelBaker baker,
            Function<Material, TextureAtlasSprite> sprites, ModelState state, ItemOverrides overrides){
        if(!context.getRootTransform().isIdentity())
            state = UnbakedGeometryHelper.composeRootTransformIntoModelState(state, context.getRootTransform());
        var first = legacy.bake(baker, legacy, sprites, state, true);
        var second = alternate.bake(baker, alternate, sprites, state, true);
        return new Baked(first, second, variantTransforms ? first.getTransforms() : context.getTransforms(),
                variantTransforms ? second.getTransforms() : context.getTransforms(), overrides, () -> {
            var selector = CHOICES.get(choice);
            return selector != null && selector.getAsBoolean();
        });
    }
    @com.rieno.gadgetsandgizmos.lib.compat.OptionalSubscriber(
            modid = com.rieno.gadgetsandgizmos.lib.GadgetsNGizmosLibrary.MOD_ID,
            value = net.neoforged.api.distmarker.Dist.CLIENT)
    public static final class Registration{
        private Registration(){}
        @net.neoforged.bus.api.SubscribeEvent
        public static void loaders(net.neoforged.neoforge.client.event.ModelEvent.RegisterGeometryLoaders event){
            event.register(ResourceLocation.fromNamespaceAndPath("gadgetsngizmos", "configurable"), Loader.INSTANCE);
            event.register(ResourceLocation.fromNamespaceAndPath("gadgetsngizmos", "extended_elements"), ExtendedElementsModel.Loader.INSTANCE);
        }
    }

    private static final class ItemPass extends BakedModelWrapper<BakedModel>{
        private final ItemTransforms transforms;
        private ItemPass(BakedModel model, ItemTransforms transforms){ super(model); this.transforms = transforms; }
        @Override public ItemTransforms getTransforms(){ return transforms; }
        @Override public BakedModel applyTransform(ItemDisplayContext context, PoseStack poses, boolean left){
            transforms.getTransform(context).apply(left, poses); return this;
        }
    }

    public static final class Loader implements IGeometryLoader<ConfigurableModel>{
        public static final Loader INSTANCE = new Loader();
        private Loader(){}
        @Override public ConfigurableModel read(JsonObject json, JsonDeserializationContext context){
            return new ConfigurableModel(ResourceLocation.parse(json.get("choice").getAsString()),
                    context.deserialize(json.getAsJsonObject("legacy"), BlockModel.class),
                    context.deserialize(json.getAsJsonObject("alternate"), BlockModel.class),
                    json.has("variant_transforms") && json.get("variant_transforms").getAsBoolean());
        }
    }
    private static final class Baked extends BakedModelWrapper<BakedModel>{
        private final BakedModel alternate;
        private final BooleanSupplier enabled;
        private final ItemTransforms transforms, alternateTransforms;
        private final ItemOverrides overrides;
        private final List<BakedModel> legacyPasses, alternatePasses;
        private Baked(BakedModel legacy, BakedModel alternate, ItemTransforms transforms, ItemTransforms alternateTransforms, ItemOverrides overrides, BooleanSupplier enabled){
            super(legacy); this.alternate = alternate; this.enabled = enabled; this.transforms = transforms; this.overrides = overrides;
            this.alternateTransforms = alternateTransforms;
            legacyPasses = passes(legacy, transforms); alternatePasses = passes(alternate, alternateTransforms);
        }
        private static List<BakedModel> passes(BakedModel model, ItemTransforms transforms){
            var result = new ArrayList<BakedModel>();
            collectPasses(model, transforms, result);
            return List.copyOf(result);
        }
        private static void collectPasses(BakedModel model, ItemTransforms transforms, List<BakedModel> target){
            if(model instanceof CompositeModel.Baked){
                for(var part : model.getRenderPasses(ItemStack.EMPTY, false)) collectPasses(part, transforms, target);
            }else target.add(new ItemPass(model, transforms));
        }
        private BakedModel selected(){ return enabled.getAsBoolean() ? alternate : originalModel; }
        @Override public ItemOverrides getOverrides(){ return overrides; }
        @Override public List<BakedQuad> getQuads(BlockState state, Direction face, RandomSource random){
            return getQuads(state, face, random, ModelData.EMPTY, null);
        }
        @Override public List<BakedQuad> getQuads(BlockState state, Direction face, RandomSource random, ModelData data, RenderType layer){
            return selected().getQuads(state, face, random, data, layer);
        }
        @Override public TextureAtlasSprite getParticleIcon(){ return selected().getParticleIcon(); }
        @Override public TextureAtlasSprite getParticleIcon(ModelData data){ return selected().getParticleIcon(data); }
        @Override public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource random, ModelData data){
            return selected().getRenderTypes(state, random, data);
        }
        @Override public List<RenderType> getRenderTypes(ItemStack stack, boolean fabulous){
            return selected().getRenderTypes(stack, fabulous);
        }
        @Override public List<BakedModel> getRenderPasses(ItemStack stack, boolean fabulous){
            return enabled.getAsBoolean() ? alternatePasses : legacyPasses;
        }
        @Override public ItemTransforms getTransforms(){ return enabled.getAsBoolean() ? alternateTransforms : transforms; }
        @Override public BakedModel applyTransform(ItemDisplayContext context, PoseStack poses, boolean left){
            getTransforms().getTransform(context).apply(left, poses); return this;
        }
    }
}
