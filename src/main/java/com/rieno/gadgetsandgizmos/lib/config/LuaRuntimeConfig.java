package com.rieno.gadgetsandgizmos.lib.config;

import com.rieno.gadgetsandgizmos.lib.script.ScriptTerminalSize;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.TranslatableEnum;

// Select the Lua engine and configure fallback terminal defaults
public final class LuaRuntimeConfig{
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.EnumValue<Runtime> RUNTIME;
    public static final ModConfigSpec.IntValue TERMINAL_WIDTH, TERMINAL_HEIGHT, MONITOR_WIDTH, MONITOR_HEIGHT;
    static{
        var builder = new ModConfigSpec.Builder();
        builder.comment("Lua runtime selection and LuaJ terminal defaults.",
                "LuaJ sizes are bounded to 160 columns, 80 rows and 8192 cells.").push("lua");
        RUNTIME = builder.comment("Lua Runtime: CC_TWEAKED_AUTO uses CC:Tweaked when installed, otherwise LuaJ.",
                        "LUAJ always uses LuaJ (Internal), even when CC:Tweaked is installed. Restart the world to apply.")
                .translation("gadgetsngizmos.configuration.lua.runtime").worldRestart()
                .defineEnum("runtime", Runtime.CC_TWEAKED_AUTO);
        TERMINAL_WIDTH = builder.comment("Default terminal columns for new LuaJ instances. CC:Tweaked defaults to 51.")
                .defineInRange("terminalWidth", 51, 1, ScriptTerminalSize.MAX_WIDTH);
        TERMINAL_HEIGHT = builder.comment("Default terminal rows for new LuaJ instances. CC:Tweaked defaults to 19.")
                .defineInRange("terminalHeight", 19, 1, ScriptTerminalSize.MAX_HEIGHT);
        MONITOR_WIDTH = builder.comment("Override LuaJ monitor columns at text scale 1. Zero uses the host's normal CC:Tweaked display sizing.")
                .defineInRange("monitorWidth", 0, 0, ScriptTerminalSize.MAX_WIDTH);
        MONITOR_HEIGHT = builder.comment("Override LuaJ monitor rows at text scale 1. Zero uses the host's normal CC:Tweaked display sizing.")
                .defineInRange("monitorHeight", 0, 0, ScriptTerminalSize.MAX_HEIGHT);
        builder.pop(); SPEC = builder.build();
    }
    private LuaRuntimeConfig(){}

    public enum Runtime implements TranslatableEnum{
        CC_TWEAKED_AUTO, LUAJ;

        @Override public Component getTranslatedName(){
            return Component.translatable("gadgetsngizmos.configuration.lua.runtime." + name());
        }
    }

    public static Runtime runtime(){ return SPEC.isLoaded() ? RUNTIME.get() : Runtime.CC_TWEAKED_AUTO; }

    // Keep native CC classes out of the selection path when the optional mod is absent
    public static boolean useComputerCraft(){
        return runtime() == Runtime.CC_TWEAKED_AUTO && ModList.get().isLoaded("computercraft");
    }

    public static ScriptTerminalSize terminalSize(){
        return ScriptTerminalSize.fit(SPEC.isLoaded() ? TERMINAL_WIDTH.get() : 51, SPEC.isLoaded() ? TERMINAL_HEIGHT.get() : 19);
    }
    public static ScriptTerminalSize monitorSize(int width, int height){
        int columns = SPEC.isLoaded() ? MONITOR_WIDTH.get() : 0, rows = SPEC.isLoaded() ? MONITOR_HEIGHT.get() : 0;
        return ScriptTerminalSize.fit(columns == 0 ? width : columns, rows == 0 ? height : rows);
    }
}
