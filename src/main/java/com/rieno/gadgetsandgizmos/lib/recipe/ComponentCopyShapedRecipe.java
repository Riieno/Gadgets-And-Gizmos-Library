package com.rieno.gadgetsandgizmos.lib.recipe;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;

// Preserve the centre ingredient's component patch when crafting an upgraded item
public final class ComponentCopyShapedRecipe extends ShapedRecipe{
    private final RecipeSerializer<?> serializer;
    public ComponentCopyShapedRecipe(ShapedRecipe recipe, RecipeSerializer<?> serializer){
        super(recipe.getGroup(), recipe.category(), recipe.pattern, recipe.getResultItem(null), recipe.showNotification());
        this.serializer = serializer;
    }
    @Override public RecipeSerializer<?> getSerializer(){ return serializer; }
    @Override public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries){
        var result = super.assemble(input, registries);
        result.applyComponents(input.getItem(input.width() / 2 + input.height() / 2 * input.width()).getComponentsPatch());
        return result;
    }
    public static final class Serializer implements RecipeSerializer<ComponentCopyShapedRecipe>{
        private final MapCodec<ComponentCopyShapedRecipe> codec = RecipeSerializer.SHAPED_RECIPE.codec().xmap(recipe -> new ComponentCopyShapedRecipe(recipe, this), recipe -> recipe);
        private final StreamCodec<RegistryFriendlyByteBuf, ComponentCopyShapedRecipe> stream = RecipeSerializer.SHAPED_RECIPE.streamCodec().map(recipe -> new ComponentCopyShapedRecipe(recipe, this), recipe -> recipe);
        @Override public MapCodec<ComponentCopyShapedRecipe> codec(){ return codec; }
        @Override public StreamCodec<RegistryFriendlyByteBuf, ComponentCopyShapedRecipe> streamCodec(){ return stream; }
    }
}
