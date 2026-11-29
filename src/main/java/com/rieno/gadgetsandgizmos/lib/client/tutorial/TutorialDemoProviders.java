package com.rieno.gadgetsandgizmos.lib.client.tutorial;

import com.google.gson.JsonArray;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Let any mod supply demo content for screens it does not own, alongside a screen's own TutorialHost demo keys.
public final class TutorialDemoProviders{
    // Demo entries under a key are objects such as {"value": "...", "label": "..."} appended by the editor
    public interface Provider{
        boolean supports(Screen screen);
        List<String> keys(Screen screen);
        default List<TutorialChoice> choices(Screen screen, String key){ return List.of(); }
        boolean apply(Screen screen, String key, JsonArray entries);
    }
    private static final Map<ResourceLocation, Provider> PROVIDERS = new LinkedHashMap<>();
    private TutorialDemoProviders(){}

    public static void register(ResourceLocation id, Provider provider){
        if(PROVIDERS.putIfAbsent(id, provider) != null) throw new IllegalArgumentException("Duplicate tutorial demo provider: " + id);
    }
    public static List<Provider> providers(Screen screen){
        var res = new ArrayList<Provider>();
        for(var provider : PROVIDERS.values()) if(provider.supports(screen)) res.add(provider);
        return res;
    }
}
