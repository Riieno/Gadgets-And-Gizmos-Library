package com.rieno.gadgetsandgizmos.lib.config;

import net.neoforged.neoforge.common.ModConfigSpec;

// Persist the client's help visibility independently of wearable items and overlay layouts
public final class OverlayInteractionConfig{
    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue CURSOR_HINTS;

    static{
        var builder = new ModConfigSpec.Builder();
        builder.push("overlay");
        CURSOR_HINTS = builder.comment("Show cursor-following help in overlay interaction and edit screens.")
                .translation("gadgetsngizmos.configuration.overlay.showCursorHints").define("showCursorHints", true);
        builder.pop();
        SPEC = builder.build();
    }
    private OverlayInteractionConfig(){}

    public static boolean cursorHints(){ return CURSOR_HINTS.get(); }
    public static void cursorHints(boolean visible){ CURSOR_HINTS.set(visible); SPEC.save(); }
}
