package com.rieno.gadgetsandgizmos.lib.client.render;

import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

// Retain baked item geometry while adding a vanilla custom renderer
public final class CustomItemModels{
    private static final Map<ResourceLocation, BakedModel> ORIGINALS = new HashMap<>();

    private CustomItemModels(){}

    // Register before model baking so reloads replace both the wrapper and original model
    public static void register(IEventBus bus, ResourceLocation id, Supplier<? extends Item> item,
                                Supplier<? extends BlockEntityWithoutLevelRenderer> renderer){
        bus.addListener((ModelEvent.ModifyBakingResult evt) -> {
            var key = ModelResourceLocation.inventory(id);
            BakedModel original = evt.getModels().get(key);
            if(original == null) throw new IllegalStateException("Missing custom item model " + id);
            ORIGINALS.put(id, original);
            evt.getModels().put(key, new BakedModelWrapper<>(original){
                @Override public boolean isCustomRenderer(){ return true; }
                @Override public BakedModel applyTransform(net.minecraft.world.item.ItemDisplayContext ctx,
                        com.mojang.blaze3d.vertex.PoseStack poses, boolean leftHand){
                    original.applyTransform(ctx, poses, leftHand);
                    return this;
                }
            });
        });
        bus.addListener((RegisterClientExtensionsEvent evt) -> evt.registerItem(new IClientItemExtensions(){
            private BlockEntityWithoutLevelRenderer instance;
            @Override public BlockEntityWithoutLevelRenderer getCustomRenderer(){
                if(instance == null) instance = renderer.get();
                return instance;
            }
        }, item.get()));
    }

    public static BakedModel original(ResourceLocation id){
        BakedModel model = ORIGINALS.get(id);
        if(model == null) throw new IllegalStateException("Custom item model has not been baked: " + id);
        return model;
    }
}
