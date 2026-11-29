package com.rieno.gadgetsandgizmos.lib.client.create;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import com.rieno.gadgetsandgizmos.lib.create.encasing.CasingAppearance;
import com.rieno.gadgetsandgizmos.lib.create.encasing.CreateCasingApi;
import com.simibubi.create.foundation.model.BakedModelHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

// Retexture a model's casing and side faces with the casing look carried in its model data
public final class CasingAppearanceModels{
    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        CONSTANTS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    private static final String CASING_SUFFIX = "_casing";

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        FUNCTIONS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    private CasingAppearanceModels(){
    }

    // Wrap a block model whose casing and side faces use the given default textures
    // A casing named "<name>_casing" uses "<name><sideSuffix>" for its sides when that texture exists
    public static BakedModel wrap(BakedModel model, ResourceLocation casingTexture, ResourceLocation sideTexture,
                                  @Nullable String sideSuffix){
        Objects.requireNonNull(model, "model");
        Objects.requireNonNull(casingTexture, "casingTexture");
        Objects.requireNonNull(sideTexture, "sideTexture");
        return model instanceof Model ? model : new Model(model, casingTexture, sideTexture, sideSuffix);
    }

    // Get the sprite a casing block shows on its faces
    public static @Nullable TextureAtlasSprite getCasingSprite(@Nullable ResourceLocation id){
        Block casing = CreateCasingApi.resolveCasingAppearance(id);
        if(casing == null) return null;
        return Minecraft.getInstance().getBlockRenderer().getBlockModel(casing.defaultBlockState()).getParticleIcon(ModelData.EMPTY);
    }

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                        HELPERS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Get the matching side sprite, or the casing sprite when the casing has none
    private static TextureAtlasSprite getSideSprite(ResourceLocation id, TextureAtlasSprite casing, @Nullable String sideSuffix){
        if(sideSuffix == null || !id.getPath().endsWith(CASING_SUFFIX)) return casing;
        String name = id.getPath().substring(0, id.getPath().length() - CASING_SUFFIX.length());
        TextureAtlasSprite side = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
                .apply(ResourceLocation.fromNamespaceAndPath(id.getNamespace(), "block/" + name + sideSuffix));
        return MissingTextureAtlasSprite.getLocation().equals(side.contents().name()) ? casing : side;
    }

    // Swap the default casing textures for the selected casing
    private static final class Model extends BakedModelWrapper<BakedModel>{
        private final ResourceLocation casingTexture;
        private final ResourceLocation sideTexture;
        private final @Nullable String sideSuffix;

        private Model(BakedModel model, ResourceLocation casingTexture, ResourceLocation sideTexture, @Nullable String sideSuffix){
            super(model);
            this.casingTexture = casingTexture;
            this.sideTexture = sideTexture;
            this.sideSuffix = sideSuffix;
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand,
                                        ModelData data, @Nullable RenderType renderType){
            List<BakedQuad> quads = originalModel.getQuads(state, side, rand, data, renderType);
            ResourceLocation id = data.get(CasingAppearance.MODEL_PROPERTY);
            TextureAtlasSprite casing = getCasingSprite(id);
            if(casing == null) return quads;
            TextureAtlasSprite sides = getSideSprite(id, casing, sideSuffix);
            return BakedModelHelper.swapSprites(quads, sprite -> {
                ResourceLocation name = sprite.contents().name();
                return name.equals(casingTexture) ? casing : name.equals(sideTexture) ? sides : sprite;
            });
        }

        @Override
        public TextureAtlasSprite getParticleIcon(ModelData data){
            TextureAtlasSprite casing = getCasingSprite(data.get(CasingAppearance.MODEL_PROPERTY));
            return casing == null ? super.getParticleIcon(data) : casing;
        }
    }
}
