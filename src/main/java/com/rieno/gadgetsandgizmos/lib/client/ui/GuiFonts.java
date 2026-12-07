package com.rieno.gadgetsandgizmos.lib.client.ui;

import com.rieno.gadgetsandgizmos.lib.mixin.GuiFontAccess;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.texture.AbstractTexture;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.Collections;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

// Scope font families to one GUI while sharing Minecraft's reloadable glyph caches
public final class GuiFonts{
    private static final Set<ResourceLocation> FILTERED = ConcurrentHashMap.newKeySet();
    private static final Map<AbstractTexture, ResourceLocation> ATLASES = Collections.synchronizedMap(new WeakHashMap<>());
    private GuiFonts(){}

    // Opt a family into smooth sampling without changing its weight, metrics or other Minecraft fonts
    public static void linearFiltering(ResourceLocation family, boolean enabled){
        Objects.requireNonNull(family);
        if(enabled) FILTERED.add(family); else FILTERED.remove(family);
    }

    // FontSet supplies the family when a reload creates each glyph atlas
    public static void trackTexture(ResourceLocation family, AbstractTexture texture){
        ATLASES.put(Objects.requireNonNull(texture), Objects.requireNonNull(family));
    }

    // Resolve late opt-ins at bind time because text render types otherwise reset filtering to nearest
    public static boolean linearFiltering(AbstractTexture texture){
        var family = ATLASES.get(texture);
        return family != null && FILTERED.contains(family);
    }

    // Use one family for plain text without changing explicitly styled font identifiers
    public static Font family(Font base, ResourceLocation family){
        return remap(base, Map.of(Style.DEFAULT_FONT, family));
    }

    // Keep measurement, wrapping, input cursors and drawing on the same font lookup
    public static Font remap(Font base, Map<ResourceLocation, ResourceLocation> families){
        Objects.requireNonNull(base);
        var ids = Map.copyOf(families);
        var access = (GuiFontAccess)(Object)base;
        return new Font(id -> access.gadgetsngizmos$fontSet(ids.getOrDefault(id, id)), access.gadgetsngizmos$filterGlyphs());
    }
}
