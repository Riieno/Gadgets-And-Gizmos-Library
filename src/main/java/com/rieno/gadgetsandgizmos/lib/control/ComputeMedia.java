package com.rieno.gadgetsandgizmos.lib.control;

import com.rieno.gadgetsandgizmos.lib.script.ScriptFileStorage;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

// Allow optional integrations to expose their removable items as compute storage without common-side dependencies.
public final class ComputeMedia{
    public record Medium(ScriptFileStorage storage, long capacity){}
    public interface Provider{
        boolean accepts(ItemStack stack);
        Medium open(MinecraftServer server, ItemStack stack) throws IOException;
    }
    private static final Map<ResourceLocation, Provider> PROVIDERS = new LinkedHashMap<>();
    private ComputeMedia(){}
    public static void register(ResourceLocation id, Provider provider){
        if(PROVIDERS.putIfAbsent(id, java.util.Objects.requireNonNull(provider)) != null) throw new IllegalArgumentException("Duplicate compute media provider: " + id);
    }
    public static boolean accepts(ItemStack stack){ return PROVIDERS.values().stream().anyMatch(provider -> provider.accepts(stack)); }
    public static Medium open(MinecraftServer server, ItemStack stack) throws IOException{
        for(var provider : PROVIDERS.values()) if(provider.accepts(stack)) return provider.open(server, stack);
        throw new IOException("Unsupported compute media");
    }
}
