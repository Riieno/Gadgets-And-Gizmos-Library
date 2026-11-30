package com.rieno.gadgetsandgizmos.lib.display;

import java.util.List;

// Share display dimensions and source modes without depending on a registered display block
public final class DisplaySurfaceLayout{
    public static final int PIXELS_PER_BLOCK = 96;
    public static final int BORDER_PIXELS = 12;
    public static final int TASKBAR_PIXELS = 14;
    public static final String AUTO = "auto";
    public static final List<String> MODES = List.of(AUTO, "acc_widgets", "acc_graph", "acc_plotter",
            "ship_information", "external", "display_link", "advanced_data_link");

    private DisplaySurfaceLayout(){}

    public static boolean opaqueBackground(String state, String mode){
        return !"compute".equals(state) && !("graph".equals(state) && "widgets".equals(mode));
    }
}
