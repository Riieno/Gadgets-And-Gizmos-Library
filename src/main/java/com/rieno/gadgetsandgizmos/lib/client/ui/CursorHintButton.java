package com.rieno.gadgetsandgizmos.lib.client.ui;

import com.rieno.gadgetsandgizmos.lib.config.OverlayInteractionConfig;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

// Share the persistent cursor-help toggle between overlay interaction screens
public final class CursorHintButton{
    private CursorHintButton(){}

    // Recreate from Screen.init so the toggle follows resolution and GUI scale changes
    public static Button create(Font font, int screenWidth, int screenHeight){
        int width = Math.min(Math.max(20, screenWidth - 16),
                Math.max(font.width(label(true)), font.width(label(false))) + 20);
        return Button.builder(label(OverlayInteractionConfig.cursorHints()), button -> {
            OverlayInteractionConfig.cursorHints(!OverlayInteractionConfig.cursorHints());
            button.setMessage(label(OverlayInteractionConfig.cursorHints()));
        }).bounds(Math.max(0, screenWidth - width - 8), Math.max(0, screenHeight - 28), width, 20).build();
    }

    private static Component label(boolean visible){
        return Component.translatable(visible ? "gadgetsngizmos.overlay.hide_cursor_hints" : "gadgetsngizmos.overlay.show_cursor_hints");
    }
}
