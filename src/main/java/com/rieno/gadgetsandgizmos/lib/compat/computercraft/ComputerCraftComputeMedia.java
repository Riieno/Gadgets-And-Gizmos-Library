package com.rieno.gadgetsandgizmos.lib.compat.computercraft;

import com.rieno.gadgetsandgizmos.lib.control.ComputeMedia;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

import java.io.IOException;

// Mount standard CC floppies directly in compute modules, retaining the native disk id and filesystem.
public final class ComputerCraftComputeMedia{
    private static boolean installed;
    private ComputerCraftComputeMedia(){}
    public static void register(){
        if(installed) return;
        installed = true;
        ComputeMedia.register(ResourceLocation.fromNamespaceAndPath("gadgetsngizmos", "computercraft_floppy"), new ComputeMedia.Provider(){
            @Override public boolean accepts(net.minecraft.world.item.ItemStack stack){
                return BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(ResourceLocation.fromNamespaceAndPath("computercraft", "disk"));
            }
            @Override public ComputeMedia.Medium open(net.minecraft.server.MinecraftServer server, net.minecraft.world.item.ItemStack stack) throws IOException{
                var media = dan200.computercraft.shared.platform.PlatformHelper.get().getMedia(stack);
                var mount = media == null ? null : media.createDataMount(stack, server.overworld());
                if(mount == null) throw new IOException("No data disk is present");
                var storage = new com.rieno.gadgetsandgizmos.lib.script.ScriptLabelledStorage(new ComputerCraftMountStorage(mount),
                        () -> media.getLabel(server.registryAccess(), stack), value -> {
                    if(!media.setLabel(stack, value)) throw new IllegalStateException("Disk label is read only");
                });
                return new ComputeMedia.Medium(storage, mount instanceof dan200.computercraft.api.filesystem.WritableMount writable ? writable.getCapacity() : 0);
            }
        });
    }
}
