package com.rieno.gadgetsandgizmos.lib.tutorial;

import java.util.Locale;

// Parse #RRGGBB and #AARRGGBB tutorial colors as ARGB values.
public final class TutorialColors{
    private TutorialColors(){}
    public static int parse(String val){
        String hex = val == null ? "" : val.strip();
        if(hex.startsWith("#")) hex = hex.substring(1);
        if((hex.length() != 6 && hex.length() != 8) || !hex.chars().allMatch(ch -> Character.digit(ch, 16) >= 0))
            throw new IllegalArgumentException("Expected #RRGGBB or #AARRGGBB color: " + val);
        long argb = Long.parseLong(hex, 16);
        return (int)(hex.length() == 6 ? 0xFF000000L | argb : argb);
    }
    public static String format(int argb){
        return (argb >>> 24) == 0xFF ? String.format(Locale.ROOT, "#%06X", argb & 0xFFFFFF) : String.format(Locale.ROOT, "#%08X", argb);
    }
}
