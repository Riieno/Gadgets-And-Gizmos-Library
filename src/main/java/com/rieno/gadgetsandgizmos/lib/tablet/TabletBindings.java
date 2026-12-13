package com.rieno.gadgetsandgizmos.lib.tablet;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

// Share the host's saved bindings with apps using the same persisted keys
public final class TabletBindings{
    private TabletBindings(){}
    public static List<TabletBinding> list(UUID tablet, ResourceLocation app){
        return list(TabletStorageApi.storage().app(tablet, app));
    }
    public static List<TabletBinding> list(CompoundTag data){
        return data.getList("Bindings", Tag.TAG_COMPOUND).stream().map(tag -> TabletBinding.fromTag((CompoundTag)tag))
                .filter(Objects::nonNull).limit(128).toList();
    }
    public static TabletBinding selected(UUID tablet, ResourceLocation app){
        return selected(TabletStorageApi.storage().app(tablet, app));
    }
    public static TabletBinding selected(CompoundTag data){ return TabletBinding.fromTag(data.getCompound("SelectedBinding")); }
    public static void save(UUID tablet, ResourceLocation app, TabletBinding binding){
        save(tablet, app, binding, true);
    }
    public static void save(UUID tablet, ResourceLocation app, TabletBinding binding, boolean select){
        Objects.requireNonNull(binding, "binding");
        TabletStorageApi.storage().updateApp(tablet, app, data -> {
            var tags = data.getList("Bindings", Tag.TAG_COMPOUND);
            tags.removeIf(tag -> binding.sameTarget(TabletBinding.fromTag((CompoundTag)tag)));
            tags.add(binding.toTag());
            while(tags.size() > 128) tags.remove(0);
            data.put("Bindings", tags); if(select) data.put("SelectedBinding", binding.toTag()); return data;
        });
    }
    public static boolean select(UUID tablet, ResourceLocation app, String key){
        for(var binding : list(tablet, app)) if(binding.key().equals(key)){
            TabletStorageApi.storage().updateApp(tablet, app, data -> { data.put("SelectedBinding", binding.toTag()); return data; });
            return true;
        }
        return false;
    }
    public static void remove(UUID tablet, ResourceLocation app, TabletBinding binding){
        TabletStorageApi.storage().updateApp(tablet, app, data -> {
            var tags = data.getList("Bindings", Tag.TAG_COMPOUND);
            tags.removeIf(tag -> binding.sameTarget(TabletBinding.fromTag((CompoundTag)tag)));
            data.put("Bindings", tags);
            if(binding.sameTarget(selected(data))) data.remove("SelectedBinding");
            return data;
        });
    }
}
