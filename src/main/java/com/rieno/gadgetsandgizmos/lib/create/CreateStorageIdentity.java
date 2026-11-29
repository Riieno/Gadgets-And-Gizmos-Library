package com.rieno.gadgetsandgizmos.lib.create;

import com.rieno.gadgetsandgizmos.lib.GadgetsNGizmosLibrary;
import com.rieno.gadgetsandgizmos.lib.inventory.ContainerStorageIdentity;
import com.simibubi.create.foundation.blockEntity.IMultiBlockEntityContainer;
import net.minecraft.resources.ResourceLocation;

// Identify shared Create storage only while its optional implementation is available
public final class CreateStorageIdentity{
    private CreateStorageIdentity(){}

    public static void register(){
        ContainerStorageIdentity.register(ResourceLocation.fromNamespaceAndPath(GadgetsNGizmosLibrary.MOD_ID, "create"),
                entity -> entity instanceof IMultiBlockEntityContainer multi ? multi.getController() : null);
    }
}
