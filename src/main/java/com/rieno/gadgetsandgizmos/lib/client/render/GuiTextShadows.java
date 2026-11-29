package com.rieno.gadgetsandgizmos.lib.client.render;

/*--------------------------------------------------------##---------------------------------------------------------

=======================================================================================================================
                                                        IMPORTS
=======================================================================================================================

------------------------------------------------------------##-----------------------------------------------------*/

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

// Keep dark GUI glyphs clear while retaining shadows on light text
public final class GuiTextShadows{
    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           CONSTANTS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    private static final Map<ResourceLocation, String> PACKAGES = new LinkedHashMap<>();
    private static final Map<Class<?>, Boolean> SCREENS = new java.util.HashMap<>();
    private static final java.util.Set<Screen> INSTANCES = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private static final ThreadLocal<Integer> DEPTH = ThreadLocal.withInitial(() -> 0);

    private GuiTextShadows(){}

    /*--------------------------------------------------------##---------------------------------------------------------

    =======================================================================================================================
                                                           FUNCTIONS
    =======================================================================================================================

    ------------------------------------------------------------##-----------------------------------------------------*/

    // Register the owning consumer's screens without depending on its implementation
    public static synchronized void registerScreens(ResourceLocation owner, String packageName){
        Objects.requireNonNull(owner, "owner");
        if(packageName == null || packageName.isBlank()) throw new IllegalArgumentException("A screen package is required");
        if(PACKAGES.putIfAbsent(owner, packageName + ".") != null)
            throw new IllegalStateException("GUI text rules are already registered for " + owner);
        SCREENS.clear();
    }

    // Apply the same rule to nested modals and inherited vanilla or Create widgets
    public static synchronized boolean isManagedScreen(Screen screen){
        if(screen == null) return false;
        if(INSTANCES.contains(screen)) return true;
        return SCREENS.computeIfAbsent(screen.getClass(), type -> {
            for(Class<?> cls = type; cls != null; cls = cls.getSuperclass()){
                String name = cls.getName();
                if(name.startsWith("com.rieno.gadgetsandgizmos.lib.")) return true;
                for(String prefix : PACKAGES.values()) if(name.startsWith(prefix)) return true;
            }
            return false;
        });
    }

    // Include a third-party configuration screen opened by the owning consumer
    public static synchronized <T extends Screen> T manage(T screen){
        INSTANCES.add(Objects.requireNonNull(screen));
        return screen;
    }

    // Include reusable HUD widgets and framebuffer GUIs which render without a screen
    public static void withPolicy(Runnable draw){
        int prev = DEPTH.get(); DEPTH.set(prev + 1);
        try{ draw.run(); }
        finally{ if(prev == 0) DEPTH.remove(); else DEPTH.set(prev); }
    }

    public static boolean isActive(Screen screen){ return DEPTH.get() > 0 || isManagedScreen(screen); }

    // Compare perceived RGB brightness independently of text opacity
    public static boolean shouldShadow(int color){
        return (color >> 16 & 255) * 2126 + (color >> 8 & 255) * 7152
                + (color & 255) * 722 >= 1440000;
    }
}
