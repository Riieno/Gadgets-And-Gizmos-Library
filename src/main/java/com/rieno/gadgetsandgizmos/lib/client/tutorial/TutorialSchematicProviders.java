package com.rieno.gadgetsandgizmos.lib.client.tutorial;

import com.rieno.gadgetsandgizmos.lib.tutorial.TutorialSchematic;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Let any mod build practice scenes from datapack schematics on screens it does not own, alongside a screen's own
// TutorialHost.applyTutorialSchematic.
public final class TutorialSchematicProviders{
    public interface Provider{
        boolean supports(Screen screen);
        // What this provider can render the schematic with on the screen; a setup is routed to the provider that
        // lists its renderer, so values must not clash with the screen's own renderers
        List<TutorialChoice> renderers(Screen screen);
        boolean apply(Screen screen, TutorialSchematic schematic, String renderer);
    }
    private static final Map<ResourceLocation, Provider> PROVIDERS = new LinkedHashMap<>();
    private TutorialSchematicProviders(){}

    public static void register(ResourceLocation id, Provider provider){
        if(PROVIDERS.putIfAbsent(id, provider) != null) throw new IllegalArgumentException("Duplicate tutorial schematic provider: " + id);
    }
    public static List<Provider> providers(Screen screen){
        var res = new ArrayList<Provider>();
        for(var provider : PROVIDERS.values()) if(provider.supports(screen)) res.add(provider);
        return res;
    }
}
