package com.rieno.gadgetsandgizmos.lib.control;

import java.util.Locale;
import java.util.Map;

// Give canonical keyboard IDs readable names on either logical side.
public final class KeyboardKeyNames{
    private static final String PREFIX = "key.keyboard.";
    private static final Map<String, String> NAMES = Map.ofEntries(
            Map.entry("left.control", "Left CTRL"), Map.entry("right.control", "Right CTRL"),
            Map.entry("left.shift", "Left SHIFT"), Map.entry("right.shift", "Right SHIFT"),
            Map.entry("left.alt", "Left ALT"), Map.entry("right.alt", "Right ALT"),
            Map.entry("left.win", "Left SUPER"), Map.entry("right.win", "Right SUPER"),
            Map.entry("left.super", "Left SUPER"), Map.entry("right.super", "Right SUPER"),
            Map.entry("apostrophe", "'"), Map.entry("comma", ","), Map.entry("minus", "-"),
            Map.entry("period", "."), Map.entry("slash", "/"), Map.entry("semicolon", ";"),
            Map.entry("equal", "="), Map.entry("left.bracket", "["), Map.entry("backslash", "\\"),
            Map.entry("right.bracket", "]"), Map.entry("grave.accent", "`"),
            Map.entry("page.up", "Page Up"), Map.entry("page.down", "Page Down"),
            Map.entry("caps.lock", "Caps Lock"), Map.entry("scroll.lock", "Scroll Lock"),
            Map.entry("num.lock", "Num Lock"), Map.entry("print.screen", "Print Screen"),
            Map.entry("keypad.add", "Keypad +"), Map.entry("keypad.subtract", "Keypad -"),
            Map.entry("keypad.multiply", "Keypad *"), Map.entry("keypad.divide", "Keypad /"),
            Map.entry("keypad.decimal", "Keypad ."), Map.entry("keypad.equal", "Keypad ="));
    private KeyboardKeyNames(){}

    public static String shortId(String key){
        if(key == null || key.isBlank()) return "unknown";
        String id = key.toLowerCase(Locale.ROOT);
        if(id.startsWith(PREFIX)) id = id.substring(PREFIX.length());
        return id.isEmpty() ? "unknown" : id.replace('.', '_').replace("control", "ctrl");
    }

    public static String plainName(String key){
        if(key == null || key.isBlank()) return "Unknown";
        String name = key.startsWith(PREFIX) ? key.substring(PREFIX.length()) : key;
        String named = NAMES.get(name);
        if(named != null) return named;
        if(name.length() == 1 || name.matches("f[0-9]+")) return name.toUpperCase(Locale.ROOT);
        StringBuilder text = new StringBuilder();
        for(String word : name.split("[._]")){
            if(word.isEmpty()) continue;
            if(!text.isEmpty()) text.append(' ');
            text.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return text.toString();
    }
}
