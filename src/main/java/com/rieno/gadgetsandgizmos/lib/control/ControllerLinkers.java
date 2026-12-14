package com.rieno.gadgetsandgizmos.lib.control;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

// Resolve saved linker references through the registered block contract
public final class ControllerLinkers{
    private ControllerLinkers(){}
    public static boolean canInstall(net.minecraft.world.item.ItemStack stack){
        return stack != null && !stack.isEmpty() && stack.getItem() instanceof ControllerLinker linker
                && linker.canInstallInController();
    }
    public static boolean isPlane(String blockId){
        ResourceLocation id = ResourceLocation.tryParse(blockId);
        return id != null && BuiltInRegistries.BLOCK.get(id) instanceof ControllerLinkerSurface;
    }
}
