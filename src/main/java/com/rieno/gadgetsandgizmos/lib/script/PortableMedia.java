package com.rieno.gadgetsandgizmos.lib.script;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.storage.LevelResource;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

// Carry the disk identity on the item while retaining its contents in the world's media directory
public final class PortableMedia{
    private static final String KEY = "GngMedia";
    private static final Map<MinecraftServer, ScriptMediaDirectories> VOLUMES = new WeakHashMap<>();
    private PortableMedia(){}
    public static UUID id(ItemStack stack){
        if(stack.isEmpty()) throw new IllegalArgumentException("A media item is required");
        CompoundTag data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        CompoundTag media = data.getCompound(KEY);
        if(media.hasUUID("Id")) return media.getUUID("Id");
        UUID id = UUID.randomUUID(); media.putUUID("Id", id); data.put(KEY, media);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data)); return id;
    }
    public static boolean matches(ItemStack stack, UUID id){
        CompoundTag media = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getCompound(KEY);
        return !stack.isEmpty() && media.hasUUID("Id") && id.equals(media.getUUID("Id"));
    }
    public static String label(ItemStack stack){
        String label = customLabel(stack);
        return label == null ? stack.getHoverName().getString() : label;
    }
    public static String customLabel(ItemStack stack){
        var name = stack.get(DataComponents.CUSTOM_NAME);
        if(name != null) return name.getString();
        String label = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getCompound(KEY).getString("Label");
        return label.isBlank() ? null : label;
    }
    public static void label(ItemStack stack, String label){
        CompoundTag data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        CompoundTag media = data.getCompound(KEY);
        media.putString("Label", label == null ? "" : label.substring(0, Math.min(64, label.length())));
        data.put(KEY, media); stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        String name = media.getString("Label");
        if(name.isBlank()) stack.remove(DataComponents.CUSTOM_NAME);
        else stack.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal(name));
    }
    public static synchronized ScriptDirectoryStorage open(MinecraftServer server, UUID id, long capacity) throws IOException{
        return open(server, id, capacity, ScriptMediaDirectories.Kind.SSD);
    }
    public static synchronized ScriptDirectoryStorage open(MinecraftServer server, UUID id, long capacity, ScriptMediaDirectories.Kind kind) throws IOException{
        var directories = VOLUMES.get(server);
        if(directories == null){
            directories = ScriptMediaDirectories.forWorld(server.getWorldPath(LevelResource.ROOT)); VOLUMES.put(server, directories);
        }
        return directories.open(id, kind, capacity);
    }
}
