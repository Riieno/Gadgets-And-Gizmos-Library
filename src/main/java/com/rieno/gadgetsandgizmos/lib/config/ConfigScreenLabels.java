package com.rieno.gadgetsandgizmos.lib.config;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

// Give config entries readable names in NeoForge's config screen when their mod has no lang entry for them
public final class ConfigScreenLabels{
    private static final String CONFIGURATION = ".configuration.";
    private static final Set<String> MOD_IDS = ConcurrentHashMap.newKeySet();
    private static final Set<String> ACRONYMS = Set.of("acc", "scm", "cpu", "ram", "ssd", "hud", "gui", "ui", "id", "fps",
            "rpm", "rgb", "url", "cc", "lod", "nbt", "api");

    // Prevent construction
    private ConfigScreenLabels(){}

    // Name a mod's untranslated config entries from their config names; translations in lang files still win
    public static void register(String modId){
        if(modId == null || !modId.matches("[a-z0-9_.-]+")) throw new IllegalArgumentException("A config label owner must be a mod id");
        MOD_IDS.add(modId);
    }

    // Get the readable name for a <modid>.configuration.<name> key, or null for other keys, tooltips, titles and sections
    public static @Nullable String label(@Nullable String key){
        if(key == null || MOD_IDS.isEmpty()) return null;
        int idx = key.indexOf(CONFIGURATION);
        if(idx <= 0 || !MOD_IDS.contains(key.substring(0, idx))) return null;
        String name = key.substring(idx + CONFIGURATION.length());
        if(name.isEmpty() || name.contains(".") || "title".equals(name)) return null;
        return humanize(name);
    }

    // Turn camelCase, snake_case and kebab-case names into title case words
    public static String humanize(String name){
        String spaced = name.replaceAll("([a-z0-9])([A-Z])", "$1 $2").replaceAll("([A-Z]+)([A-Z][a-z])", "$1 $2")
                .replaceAll("([A-Za-z])([0-9])", "$1 $2").replace('_', ' ').replace('-', ' ').strip();
        StringBuilder res = new StringBuilder();
        for(String word : spaced.split("\\s+")){
            if(word.isEmpty()) continue;
            if(!res.isEmpty()) res.append(' ');
            String lower = word.toLowerCase(Locale.ROOT);
            res.append(ACRONYMS.contains(lower) ? lower.toUpperCase(Locale.ROOT) : Character.toUpperCase(word.charAt(0)) + word.substring(1));
        }
        return res.toString();
    }
}
